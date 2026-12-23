(function () {
    'use strict';

    const PIXELS_PER_BLOCK = 16.0;
    const VANILLA_GROUND_QUADRATIC_FACTOR = (20.0 * 0.98) / (1.0 - 0.6 * 0.91); // 43.171806 (DataDrivenMarioEntity.getNavigationSpeedModifier)

    let openDialogAction = null;
    let toggleTreadmillAction = null;
    let treadmillGroup = null;
    let treadmillActive = false;
    let treadmillSpeedBps = 1.85;
    let treadmillDirection = 1; // +1 = sol recule vers +Z (mob marche vers -Z)
    let treadmillOffset = 0;
    let lastFrameMs = 0;
    let rafId = null;

    function isFootBoneName(name) {
        if (!name) return false;
        const n = name.toLowerCase();
        return n.includes('foot') || n.includes('leg') || n.includes('pied') || n.includes('jambe') || n.includes('paw') || n.includes('shoe');
    }

    function getAllGroups() {
        return (typeof Group !== 'undefined' && Array.isArray(Group.all)) ? Group.all : [];
    }

    function sampleBoneWorldPositions(group, anim, sampleCount) {
        const length = Math.max(0.05, Number(anim.length) || 1.0);
        const samples = [];
        const prevTime = Timeline.time;
        const prevAnim = Animation.selected;

        if (prevAnim !== anim) {
            anim.select();
        }

        const vec = new THREE.Vector3();
        for (let i = 0; i <= sampleCount; i++) {
            const t = (i / sampleCount) * length;
            Timeline.setTime(t, false);
            if (typeof Animator !== 'undefined' && typeof Animator.preview === 'function') {
                Animator.preview(true);
            }
            if (group.mesh) {
                group.mesh.updateMatrixWorld(true);
                group.mesh.getWorldPosition(vec);
                samples.push({ t, x: vec.x, y: vec.y, z: vec.z });
            }
        }

        if (prevAnim && prevAnim !== anim) {
            prevAnim.select();
        }
        Timeline.setTime(prevTime, false);
        if (typeof Animator !== 'undefined' && typeof Animator.preview === 'function') {
            Animator.preview(true);
        }
        return samples;
    }

    /**
     * Calcule la vitesse horizontale en phase d'appui au sol (pied le plus bas)
     * afin d'obtenir la vitesse exacte sans glissement de pieds (blocs/sec).
     */
    function computeFootStanceSpeedBps(samples) {
        if (!samples || samples.length < 4) return null;

        let minY = Infinity;
        let maxY = -Infinity;
        for (const s of samples) {
            if (s.y < minY) minY = s.y;
            if (s.y > maxY) maxY = s.y;
        }
        const yRange = Math.max(0.001, maxY - minY);
        const groundThreshold = minY + Math.max(0.35, yRange * 0.25);

        const speedsPxPerSec = [];
        for (let i = 1; i < samples.length; i++) {
            const a = samples[i - 1];
            const b = samples[i];
            const dt = b.t - a.t;
            if (dt <= 0.0001) continue;
            // Phase d'appui au sol : le pied est proche de son point le plus bas
            if (a.y <= groundThreshold && b.y <= groundThreshold) {
                const dz = Math.abs(b.z - a.z);
                const pxPerSec = dz / dt;
                if (pxPerSec > 0.05) {
                    speedsPxPerSec.push(pxPerSec);
                }
            }
        }

        if (speedsPxPerSec.length === 0) {
            // Fallback : amplitude totale Z * 2 / durée du cycle (utile si les pieds ne lèvent pas en Y)
            let minZ = Infinity;
            let maxZ = -Infinity;
            for (const s of samples) {
                if (s.z < minZ) minZ = s.z;
                if (s.z > maxZ) maxZ = s.z;
            }
            const length = samples[samples.length - 1].t - samples[0].t;
            if (length <= 0.001) return null;
            const pxPerSec = ((maxZ - minZ) * 2.0) / length;
            return {
                bps: pxPerSec / PIXELS_PER_BLOCK,
                pxPerSec,
                method: 'amplitude Z (fallback)'
            };
        }

        speedsPxPerSec.sort((u, v) => u - v);
        // Médiane des vitesses au sol (robuste aux pics d'interpolation)
        const mid = Math.floor(speedsPxPerSec.length / 2);
        const medianPxPerSec = speedsPxPerSec.length % 2 === 0
            ? (speedsPxPerSec[mid - 1] + speedsPxPerSec[mid]) * 0.5
            : speedsPxPerSec[mid];

        return {
            bps: medianPxPerSec / PIXELS_PER_BLOCK,
            pxPerSec: medianPxPerSec,
            method: 'appui au sol (médiane)'
        };
    }

    /**
     * Tente aussi de lire une formule Molang linéaire sur Z (ex: "-q.anim_time*90*0.09").
     */
    function tryDetectMolangSpeed(anim) {
        if (!anim || !anim.animators) return null;
        for (const key of Object.keys(anim.animators)) {
            const animator = anim.animators[key];
            if (!animator || !Array.isArray(animator.position)) continue;
            for (const kf of animator.position) {
                const dp = kf.data_points && kf.data_points[0];
                if (!dp || typeof dp.z !== 'string') continue;
                const expr = dp.z.replace(/\s+/g, '');
                if (!expr.includes('anim_time')) continue;
                // Évalue f(1) - f(0) en remplaçant q.anim_time / query.anim_time
                try {
                    const evalAt = (val) => {
                        const jsExpr = expr.replace(/(?:query|q)\.anim_time/g, String(val));
                        if (!/^[0-9+\-*/().]+$/.test(jsExpr)) return NaN;
                        return Function('"use strict"; return (' + jsExpr + ');')();
                    };
                    const z0 = evalAt(0);
                    const z1 = evalAt(1);
                    if (Number.isFinite(z0) && Number.isFinite(z1)) {
                        const pxPerSec = Math.abs(z1 - z0);
                        if (pxPerSec > 0.01) {
                            return {
                                bps: pxPerSec / PIXELS_PER_BLOCK,
                                pxPerSec,
                                expr: dp.z,
                                bone: animator.name || key
                            };
                        }
                    }
                } catch (_) {
                    // Ignore les expressions Molang non linéaires
                }
            }
        }
        return null;
    }

    function analyzeSelectedAnimation(selectedBoneUuid) {
        const anim = Animation.selected;
        if (!anim) {
            return { error: 'Aucune animation sélectionnée. Passez en onglet Animate et sélectionnez une animation (ex: walk ou run).' };
        }

        const molang = tryDetectMolangSpeed(anim);
        const allGroups = getAllGroups();
        let targetBones = [];

        if (selectedBoneUuid && selectedBoneUuid !== 'auto') {
            const found = allGroups.find(g => g.uuid === selectedBoneUuid);
            if (found) targetBones = [found];
        } else {
            targetBones = allGroups.filter(g => isFootBoneName(g.name));
        }

        const results = [];
        for (const bone of targetBones) {
            const samples = sampleBoneWorldPositions(bone, anim, 48);
            const res = computeFootStanceSpeedBps(samples);
            if (res && res.bps > 0.01) {
                results.push({ bone: bone.name, ...res });
            }
        }

        let avgBps = 0;
        let method = 'Aucune';
        if (molang) {
            avgBps = molang.bps;
            method = `Formule Molang (${molang.bone}: ${molang.expr})`;
        } else if (results.length > 0) {
            avgBps = results.reduce((acc, r) => acc + r.bps, 0) / results.length;
            method = `${results.length} bone(s) analysé(s) (${results.map(r => r.bone).join(', ')})`;
        } else {
            return {
                error: 'Aucun mouvement de pied détecté. Sélectionnez manuellement un bone de pied/jambe dans la liste.',
                animName: anim.name,
                length: anim.length
            };
        }

        return {
            animName: anim.name,
            length: Number(anim.length) || 1.0,
            bps: avgBps,
            pxPerSec: avgBps * PIXELS_PER_BLOCK,
            blocksPerTick: avgBps / 20.0,
            method,
            details: results,
            molang
        };
    }

    // =========================================================================
    // TAPIS ROULANT EN DIRECT DANS LE VIEWPORT BLOCKBENCH (VÉRIF VISUELLE)
    // =========================================================================

    function buildTreadmillMesh() {
        if (treadmillGroup) return treadmillGroup;
        const group = new THREE.Group();
        group.name = 'mario_speed_treadmill';

        const gridMat = new THREE.LineBasicMaterial({ color: 0x33ddff, transparent: true, opacity: 0.75 });
        const accentMat = new THREE.LineBasicMaterial({ color: 0xffcc33, transparent: true, opacity: 0.9 });

        // Bandes espacées de 16 px (= 1 bloc Minecraft) qui défilent sous les pieds du mob
        const width = 48; // 3 blocs de large
        const length = 128; // 8 blocs de long
        const step = 16;

        for (let z = -length / 2; z <= length / 2; z += step) {
            const geom = new THREE.BufferGeometry().setFromPoints([
                new THREE.Vector3(-width / 2, 0.05, z),
                new THREE.Vector3(width / 2, 0.05, z)
            ]);
            const isMajor = Math.abs(z) % 32 === 0;
            group.add(new THREE.Line(geom, isMajor ? accentMat : gridMat));
        }

        for (let x = -width / 2; x <= width / 2; x += step) {
            const geom = new THREE.BufferGeometry().setFromPoints([
                new THREE.Vector3(x, 0.05, -length / 2),
                new THREE.Vector3(x, 0.05, length / 2)
            ]);
            group.add(new THREE.Line(geom, gridMat));
        }

        treadmillGroup = group;
        return group;
    }

    function updateTreadmillLoop(nowMs) {
        if (!treadmillActive) {
            rafId = null;
            return;
        }
        if (lastFrameMs === 0) lastFrameMs = nowMs;
        const dt = Math.min(0.1, (nowMs - lastFrameMs) / 1000.0);
        lastFrameMs = nowMs;

        const isPlaying = (typeof Timeline !== 'undefined' && Timeline.playing);
        if (isPlaying && treadmillGroup) {
            const pxPerSec = treadmillSpeedBps * PIXELS_PER_BLOCK;
            treadmillOffset = (treadmillOffset + pxPerSec * dt * treadmillDirection) % 32;
            treadmillGroup.position.z = treadmillOffset;
        }
        rafId = requestAnimationFrame(updateTreadmillLoop);
    }

    function setTreadmillEnabled(enabled) {
        treadmillActive = !!enabled;
        const scene = (typeof Canvas !== 'undefined' && Canvas.scene) ? Canvas.scene : null;
        if (treadmillActive) {
            const mesh = buildTreadmillMesh();
            if (scene && !mesh.parent) {
                scene.add(mesh);
            }
            lastFrameMs = 0;
            if (!rafId) {
                rafId = requestAnimationFrame(updateTreadmillLoop);
            }
            Blockbench.showQuickMessage(`Tapis roulant ON (${treadmillSpeedBps.toFixed(2)} blocs/s)`, 1600);
        } else {
            if (treadmillGroup && treadmillGroup.parent) {
                treadmillGroup.parent.remove(treadmillGroup);
            }
            if (rafId) {
                cancelAnimationFrame(rafId);
                rafId = null;
            }
            Blockbench.showQuickMessage('Tapis roulant OFF', 1200);
        }
    }

    function copyText(text, label) {
        if (typeof clipbench !== 'undefined' && typeof clipbench.setText === 'function') {
            clipbench.setText(text);
        } else if (navigator.clipboard && navigator.clipboard.writeText) {
            navigator.clipboard.writeText(text);
        }
        Blockbench.showQuickMessage(`Copié : ${label}`, 1800);
    }

    function openSpeedCalculatorDialog() {
        const allGroups = getAllGroups();
        const boneOptions = { auto: 'Auto (pieds / jambes détectés)' };
        for (const g of allGroups) {
            boneOptions[g.uuid] = g.name + (isFootBoneName(g.name) ? ' ★' : '');
        }

        const mobIdGuess = (Project && Project.name ? Project.name : 'mob')
            .toLowerCase()
            .replace(/[^a-z0-9_]/g, '_');

        const dialog = new Dialog({
            id: 'mario_walk_speed_dialog',
            title: 'Mario Overworld — Calculateur de Vitesse de Marche',
            width: 560,
            lines: [
                `<div id="mario_speed_panel" style="line-height:1.5; font-size:13px;">
                    <div style="margin-bottom:10px; padding:8px; background:var(--color-back); border-radius:4px;">
                        <label style="display:block; margin-bottom:4px;"><b>Bone à analyser :</b></label>
                        <select id="mario_bone_select" style="width:100%; padding:4px; background:var(--color-ui); color:var(--color-text); border:1px solid var(--color-border);">
                            ${Object.entries(boneOptions).map(([k, v]) => `<option value="${k}">${v}</option>`).join('')}
                        </select>
                        <div style="display:flex; gap:8px; margin-top:8px;">
                            <div style="flex:1;">
                                <label><b>ID Mob (mobs.json) :</b></label>
                                <input id="mario_mob_id" type="text" value="${mobIdGuess}" style="width:100%; padding:4px; background:var(--color-ui); color:var(--color-text); border:1px solid var(--color-border);" />
                            </div>
                            <div style="flex:1;">
                                <label><b>movement_speed (base) :</b></label>
                                <input id="mario_base_speed" type="number" step="0.01" value="0.24" style="width:100%; padding:4px; background:var(--color-ui); color:var(--color-text); border:1px solid var(--color-border);" />
                            </div>
                        </div>
                        <button id="mario_btn_analyze" style="margin-top:8px; width:100%;">🔍 Analyser l'animation sélectionnée</button>
                    </div>

                    <div id="mario_speed_output" style="padding:10px; background:var(--color-back); border-radius:4px; margin-bottom:10px;">
                        <i>Cliquez sur « Analyser l'animation sélectionnée » pour mesurer la vitesse exacte en blocs/sec.</i>
                    </div>

                    <div style="padding:8px; background:var(--color-back); border-radius:4px;">
                        <b>🎯 Tapis roulant en direct (vérification sans glissement) :</b>
                        <div style="display:flex; align-items:center; gap:8px; margin-top:6px;">
                            <input id="mario_treadmill_slider" type="range" min="0.2" max="8.0" step="0.05" value="${treadmillSpeedBps.toFixed(2)}" style="flex:1;" />
                            <span id="mario_treadmill_val" style="min-width:92px; text-align:right; font-weight:bold;">${treadmillSpeedBps.toFixed(2)} b/s</span>
                        </div>
                        <div style="display:flex; gap:8px; margin-top:8px;">
                            <button id="mario_btn_treadmill" style="flex:1;">${treadmillActive ? '⏹️ Stop Tapis Roulant' : '▶️ Activer Tapis Roulant'}</button>
                            <button id="mario_btn_flip_dir" style="flex:1;">⇄ Inverser sens sol</button>
                        </div>
                    </div>
                </div>`
            ],
            buttons: ['Fermer'],
            onOpen() {
                const root = document.getElementById('mario_speed_panel');
                if (!root) return;

                const boneSel = root.querySelector('#mario_bone_select');
                const mobIdInput = root.querySelector('#mario_mob_id');
                const baseSpeedInput = root.querySelector('#mario_base_speed');
                const output = root.querySelector('#mario_speed_output');
                const slider = root.querySelector('#mario_treadmill_slider');
                const sliderVal = root.querySelector('#mario_treadmill_val');
                const btnAnalyze = root.querySelector('#mario_btn_analyze');
                const btnTreadmill = root.querySelector('#mario_btn_treadmill');
                const btnFlip = root.querySelector('#mario_btn_flip_dir');

                const renderAnalysis = () => {
                    const res = analyzeSelectedAnimation(boneSel.value);
                    if (res.error) {
                        output.innerHTML = `<span style="color:#ff6b6b;">⚠️ ${res.error}</span>`;
                        return;
                    }
                    const bps = res.bps;
                    treadmillSpeedBps = Number(bps.toFixed(3));
                    slider.value = Math.min(8.0, Math.max(0.2, bps)).toFixed(2);
                    sliderVal.textContent = `${bps.toFixed(2)} b/s`;

                    const baseSpeed = Math.max(0.01, parseFloat(baseSpeedInput.value) || 0.24);
                    const requiredF1 = Math.sqrt(bps / VANILLA_GROUND_QUADRATIC_FACTOR);
                    const navMod = requiredF1 / baseSpeed;
                    const suggestedMoveSpeed = requiredF1;
                    const isRun = (res.animName || '').toLowerCase().includes('run') || (res.animName || '').toLowerCase().includes('flee');
                    const jsonField = isRun ? 'run_speed' : 'walk_speed';
                    const jsonSnippet = `"${jsonField}": ${bps.toFixed(3)}`;

                    output.innerHTML = `
                        <div><b>Animation :</b> <code>${res.animName}</code> (${res.length.toFixed(2)}s)</div>
                        <div><b>Méthode :</b> ${res.method}</div>
                        <hr style="border-color:var(--color-border); margin:6px 0;" />
                        <div style="font-size:15px;"><b>Vitesse exacte :</b> <span style="color:#4cd8ff;">${bps.toFixed(3)} blocs/sec</span> (${res.pxPerSec.toFixed(2)} px/s · ${res.blocksPerTick.toFixed(3)} b/tick)</div>
                        <div><b>Modificateur navigation (pour movement_speed=${baseSpeed.toFixed(2)}) :</b> <code>${navMod.toFixed(3)}x</code></div>
                        <div><b>movement_speed Vanilla équivalent (1.0x) :</b> <code>${suggestedMoveSpeed.toFixed(4)}</code></div>
                        <div style="display:flex; gap:8px; margin-top:8px;">
                            <button id="mario_copy_json" style="flex:1;">📋 Copier "${jsonField}" pour mobs.json</button>
                        </div>
                    `;
                    const cJson = output.querySelector('#mario_copy_json');
                    if (cJson) cJson.onclick = () => copyText(jsonSnippet, jsonSnippet);
                };

                btnAnalyze.onclick = renderAnalysis;
                slider.oninput = () => {
                    treadmillSpeedBps = parseFloat(slider.value) || 1.0;
                    sliderVal.textContent = `${treadmillSpeedBps.toFixed(2)} b/s`;
                };
                btnTreadmill.onclick = () => {
                    setTreadmillEnabled(!treadmillActive);
                    btnTreadmill.textContent = treadmillActive ? '⏹️ Stop Tapis Roulant' : '▶️ Activer Tapis Roulant';
                };
                btnFlip.onclick = () => {
                    treadmillDirection *= -1;
                    Blockbench.showQuickMessage(`Sens du tapis : ${treadmillDirection > 0 ? '+Z' : '-Z'}`, 1200);
                };

                if (Animation.selected) {
                    renderAnalysis();
                }
            }
        });
        dialog.show();
    }

    Plugin.register('mario_walk_speed_calculator', {
        title: 'Mario Overworld — Walk Speed Calculator',
        author: 'Antigravity / Super Mario: Overworld',
        icon: 'directions_run',
        description: 'Mesure la vitesse de marche/course (blocs/sec) d\'une animation Blockbench pour calibrer mobs.json sans glissement de pieds, avec tapis roulant 3D en direct.',
        version: '1.0.0',
        variant: 'both',
        onload() {
            openDialogAction = new Action('mario_open_walk_speed_calc', {
                name: 'Calculer vitesse de marche (Mario Mod)',
                description: 'Calcule walk_speed / run_speed en blocs/sec depuis l\'animation courante',
                icon: 'directions_run',
                click() {
                    openSpeedCalculatorDialog();
                }
            });

            toggleTreadmillAction = new Action('mario_toggle_speed_treadmill', {
                name: 'Basculer le tapis roulant (Mario Mod)',
                description: 'Affiche/masque la grille mobile sous le mob pour vérifier le glissement de pieds',
                icon: 'grid_on',
                click() {
                    setTreadmillEnabled(!treadmillActive);
                }
            });

            MenuBar.addAction(openDialogAction, 'animation');
            MenuBar.addAction(toggleTreadmillAction, 'animation');
        },
        onunload() {
            setTreadmillEnabled(false);
            if (openDialogAction) openDialogAction.delete();
            if (toggleTreadmillAction) toggleTreadmillAction.delete();
        }
    });
})();

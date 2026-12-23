package net.mario.mario_overworld.client.particle.snowstorm;

import com.google.gson.JsonElement;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.mario.mario_overworld.Mario_overworld;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * Évaluateur MoLang léger et autonome pour les fichiers Snowstorm (.particle.json).
 */
@Environment(EnvType.CLIENT)
public final class MolangExpr {
    public static final MolangExpr ZERO = constant(0.0F);
    public static final MolangExpr ONE = constant(1.0F);

    @FunctionalInterface
    public interface Node {
        float eval(Context ctx);
    }

    public static final class Context {
        public float particleAge;
        public float particleLifetime = 1.0F;
        public float particleRandom1;
        public float particleRandom2;
        public float particleRandom3;
        public float particleRandom4;
        public float emitterAge;
        public float emitterLifetime = 1.0F;
        public float emitterRandom1;
        public float emitterRandom2;
        public float emitterRandom3;
        public float emitterRandom4;
        public RandomSource random = RandomSource.create();
    }

    private final Node root;
    private final Float constantValue;

    private MolangExpr(Node root, Float constantValue) {
        this.root = root;
        this.constantValue = constantValue;
    }

    public static MolangExpr constant(float value) {
        return new MolangExpr(ctx -> value, value);
    }

    public boolean isConstant() {
        return this.constantValue != null;
    }

    public float eval(Context ctx) {
        if (this.constantValue != null) {
            return this.constantValue;
        }
        float v = this.root.eval(ctx);
        return Float.isFinite(v) ? v : 0.0F;
    }

    public static MolangExpr parse(JsonElement el, MolangExpr fallback) {
        if (el == null || el.isJsonNull()) {
            return fallback;
        }
        if (el.isJsonPrimitive()) {
            if (el.getAsJsonPrimitive().isNumber()) {
                return constant(el.getAsFloat());
            }
            if (el.getAsJsonPrimitive().isBoolean()) {
                return constant(el.getAsBoolean() ? 1.0F : 0.0F);
            }
            return parse(el.getAsString(), fallback);
        }
        return fallback;
    }

    public static MolangExpr parse(String raw, MolangExpr fallback) {
        if (raw == null) {
            return fallback;
        }
        String trimmed = raw.trim();
        if (trimmed.isEmpty()) {
            return fallback;
        }
        try {
            return constant(Float.parseFloat(trimmed));
        } catch (NumberFormatException ignored) {
        }
        try {
            Parser parser = new Parser(trimmed);
            Node node = parser.parseExpression();
            parser.ensureEnd();
            return new MolangExpr(node, null);
        } catch (Exception e) {
            Mario_overworld.LOGGER.warn("Invalid Molang expression '{}': {}", trimmed, e.getMessage());
            return fallback;
        }
    }

    private static final class Parser {
        private final String input;
        private int pos = 0;

        private Parser(String input) {
            this.input = input;
        }

        private void skipWhitespace() {
            while (this.pos < this.input.length() && Character.isWhitespace(this.input.charAt(this.pos))) {
                this.pos++;
            }
        }

        private boolean match(char c) {
            this.skipWhitespace();
            if (this.pos < this.input.length() && this.input.charAt(this.pos) == c) {
                this.pos++;
                return true;
            }
            return false;
        }

        private boolean matchStr(String s) {
            this.skipWhitespace();
            if (this.input.startsWith(s, this.pos)) {
                this.pos += s.length();
                return true;
            }
            return false;
        }

        private void ensureEnd() {
            this.skipWhitespace();
            if (this.pos < this.input.length()) {
                throw new IllegalArgumentException("Unexpected token '" + this.input.substring(this.pos) + "'");
            }
        }

        private Node parseExpression() {
            Node cond = this.parseOr();
            if (this.match('?')) {
                Node whenTrue = this.parseExpression();
                if (!this.match(':')) {
                    throw new IllegalArgumentException("Expected ':' in ternary expression");
                }
                Node whenFalse = this.parseExpression();
                return ctx -> cond.eval(ctx) != 0.0F ? whenTrue.eval(ctx) : whenFalse.eval(ctx);
            }
            return cond;
        }

        private Node parseOr() {
            Node left = this.parseAnd();
            while (this.matchStr("||")) {
                Node right = this.parseAnd();
                Node prev = left;
                left = ctx -> (prev.eval(ctx) != 0.0F || right.eval(ctx) != 0.0F) ? 1.0F : 0.0F;
            }
            return left;
        }

        private Node parseAnd() {
            Node left = this.parseComparison();
            while (this.matchStr("&&")) {
                Node right = this.parseComparison();
                Node prev = left;
                left = ctx -> (prev.eval(ctx) != 0.0F && right.eval(ctx) != 0.0F) ? 1.0F : 0.0F;
            }
            return left;
        }

        private Node parseComparison() {
            Node left = this.parseAddSub();
            while (true) {
                if (this.matchStr("<=")) {
                    Node right = this.parseAddSub();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) <= right.eval(ctx) ? 1.0F : 0.0F;
                } else if (this.matchStr(">=")) {
                    Node right = this.parseAddSub();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) >= right.eval(ctx) ? 1.0F : 0.0F;
                } else if (this.matchStr("==")) {
                    Node right = this.parseAddSub();
                    Node prev = left;
                    left = ctx -> Math.abs(prev.eval(ctx) - right.eval(ctx)) < 1.0E-5F ? 1.0F : 0.0F;
                } else if (this.matchStr("!=")) {
                    Node right = this.parseAddSub();
                    Node prev = left;
                    left = ctx -> Math.abs(prev.eval(ctx) - right.eval(ctx)) >= 1.0E-5F ? 1.0F : 0.0F;
                } else if (this.match('<')) {
                    Node right = this.parseAddSub();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) < right.eval(ctx) ? 1.0F : 0.0F;
                } else if (this.match('>')) {
                    Node right = this.parseAddSub();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) > right.eval(ctx) ? 1.0F : 0.0F;
                } else {
                    return left;
                }
            }
        }

        private Node parseAddSub() {
            Node left = this.parseMulDiv();
            while (true) {
                if (this.match('+')) {
                    Node right = this.parseMulDiv();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) + right.eval(ctx);
                } else if (this.match('-')) {
                    Node right = this.parseMulDiv();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) - right.eval(ctx);
                } else {
                    return left;
                }
            }
        }

        private Node parseMulDiv() {
            Node left = this.parseUnary();
            while (true) {
                if (this.match('*')) {
                    Node right = this.parseUnary();
                    Node prev = left;
                    left = ctx -> prev.eval(ctx) * right.eval(ctx);
                } else if (this.match('/')) {
                    Node right = this.parseUnary();
                    Node prev = left;
                    left = ctx -> {
                        float d = right.eval(ctx);
                        return Math.abs(d) < 1.0E-6F ? 0.0F : prev.eval(ctx) / d;
                    };
                } else {
                    return left;
                }
            }
        }

        private Node parseUnary() {
            if (this.match('-')) {
                Node inner = this.parseUnary();
                return ctx -> -inner.eval(ctx);
            }
            if (this.match('+')) {
                return this.parseUnary();
            }
            if (this.match('!')) {
                Node inner = this.parseUnary();
                return ctx -> inner.eval(ctx) == 0.0F ? 1.0F : 0.0F;
            }
            return this.parsePrimary();
        }

        private Node parsePrimary() {
            this.skipWhitespace();
            if (this.match('(')) {
                Node inner = this.parseExpression();
                if (!this.match(')')) {
                    throw new IllegalArgumentException("Expected closing ')'");
                }
                return inner;
            }
            if (this.pos < this.input.length()) {
                char c = this.input.charAt(this.pos);
                if (Character.isDigit(c) || c == '.') {
                    int start = this.pos;
                    while (this.pos < this.input.length()) {
                        char ch = this.input.charAt(this.pos);
                        if (Character.isDigit(ch) || ch == '.') {
                            this.pos++;
                        } else {
                            break;
                        }
                    }
                    if (this.pos < this.input.length() && (this.input.charAt(this.pos) == 'e' || this.input.charAt(this.pos) == 'E')) {
                        int expPos = this.pos + 1;
                        if (expPos < this.input.length() && (this.input.charAt(expPos) == '+' || this.input.charAt(expPos) == '-')) {
                            expPos++;
                        }
                        int digitsStart = expPos;
                        while (expPos < this.input.length() && Character.isDigit(this.input.charAt(expPos))) {
                            expPos++;
                        }
                        if (expPos > digitsStart) {
                            this.pos = expPos;
                        }
                    }
                    float val = Float.parseFloat(this.input.substring(start, this.pos));
                    return ctx -> val;
                }
                if (Character.isLetter(c) || c == '_') {
                    int start = this.pos;
                    while (this.pos < this.input.length()) {
                        char ch = this.input.charAt(this.pos);
                        if (Character.isLetterOrDigit(ch) || ch == '_' || ch == '.') {
                            this.pos++;
                        } else {
                            break;
                        }
                    }
                    String ident = this.input.substring(start, this.pos).toLowerCase(Locale.ROOT);
                    if (this.match('(')) {
                        List<Node> args = new ArrayList<>();
                        this.skipWhitespace();
                        if (!this.match(')')) {
                            do {
                                args.add(this.parseExpression());
                            } while (this.match(','));
                            if (!this.match(')')) {
                                throw new IllegalArgumentException("Expected closing ')' after function args");
                            }
                        }
                        return buildFunction(ident, args);
                    }
                    return resolveVariable(ident);
                }
            }
            throw new IllegalArgumentException("Unexpected token at position " + this.pos);
        }

        private static Node resolveVariable(String ident) {
            String key = ident;
            if (key.startsWith("variable.")) {
                key = key.substring("variable.".length());
            } else if (key.startsWith("v.")) {
                key = key.substring("v.".length());
            } else if (key.startsWith("query.")) {
                key = key.substring("query.".length());
            } else if (key.startsWith("q.")) {
                key = key.substring("q.".length());
            }
            return switch (key) {
                case "particle_age" -> ctx -> ctx.particleAge;
                case "particle_lifetime" -> ctx -> ctx.particleLifetime;
                case "particle_random_1" -> ctx -> ctx.particleRandom1;
                case "particle_random_2" -> ctx -> ctx.particleRandom2;
                case "particle_random_3" -> ctx -> ctx.particleRandom3;
                case "particle_random_4" -> ctx -> ctx.particleRandom4;
                case "emitter_age" -> ctx -> ctx.emitterAge;
                case "emitter_lifetime" -> ctx -> ctx.emitterLifetime;
                case "emitter_random_1" -> ctx -> ctx.emitterRandom1;
                case "emitter_random_2" -> ctx -> ctx.emitterRandom2;
                case "emitter_random_3" -> ctx -> ctx.emitterRandom3;
                case "emitter_random_4" -> ctx -> ctx.emitterRandom4;
                case "math.pi", "pi" -> ctx -> (float) Math.PI;
                default -> ctx -> 0.0F;
            };
        }

        private static Node buildFunction(String fn, List<Node> args) {
            return switch (fn) {
                case "math.sin" -> ctx -> Mth.sin(arg(args, 0, ctx) * Mth.DEG_TO_RAD);
                case "math.cos" -> ctx -> Mth.cos(arg(args, 0, ctx) * Mth.DEG_TO_RAD);
                case "math.abs" -> ctx -> Math.abs(arg(args, 0, ctx));
                case "math.floor" -> ctx -> (float) Math.floor(arg(args, 0, ctx));
                case "math.ceil" -> ctx -> (float) Math.ceil(arg(args, 0, ctx));
                case "math.round" -> ctx -> Math.round(arg(args, 0, ctx));
                case "math.sqrt" -> ctx -> (float) Math.sqrt(Math.max(0.0F, arg(args, 0, ctx)));
                case "math.pow" -> ctx -> (float) Math.pow(arg(args, 0, ctx), arg(args, 1, ctx));
                case "math.min" -> ctx -> Math.min(arg(args, 0, ctx), arg(args, 1, ctx));
                case "math.max" -> ctx -> Math.max(arg(args, 0, ctx), arg(args, 1, ctx));
                case "math.clamp" -> ctx -> Mth.clamp(arg(args, 0, ctx), arg(args, 1, ctx), arg(args, 2, ctx));
                case "math.lerp" -> ctx -> Mth.lerp(arg(args, 2, ctx), arg(args, 0, ctx), arg(args, 1, ctx));
                case "math.mod" -> ctx -> {
                    float d = arg(args, 1, ctx);
                    return Math.abs(d) < 1.0E-6F ? 0.0F : arg(args, 0, ctx) % d;
                };
                case "math.random" -> ctx -> {
                    float a = arg(args, 0, ctx);
                    float b = args.size() > 1 ? arg(args, 1, ctx) : 1.0F;
                    return a + ctx.random.nextFloat() * (b - a);
                };
                default -> ctx -> 0.0F;
            };
        }

        private static float arg(List<Node> args, int idx, Context ctx) {
            return idx < args.size() ? args.get(idx).eval(ctx) : 0.0F;
        }
    }
}

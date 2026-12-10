package opencv.colors;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.regex.MatchResult;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

final class ColorCalls {
    private static final String NUMBER = "([+-]?(?:[0-9]+(?:\\.[0-9]*)?|\\.[0-9]+)(?:[eE][+-]?[0-9]+)?[fFlL]?)";
    private static final String COMMA = "\\s*,\\s*";
    private static final String IDENTIFIER = "[a-zA-Z_]\\w*";
    private static final String SCALAR = "cv\\s*::\\s*Scalar";
    private static final String TRIPLE = NUMBER + COMMA + NUMBER + COMMA + NUMBER;
    private static final String CALL = "(?:" + SCALAR + "\\s*\\(\\s*" + TRIPLE
            + "(?:" + COMMA + NUMBER + ")?\\s*\\)|CV_RGB\\s*\\(\\s*" + TRIPLE + "\\s*\\))";

    // shortcut: infer channel order from simple same-file cvtColor calls and inRange operands, upgrade if semantic dataflow becomes available.
    private static final Pattern EVENTS = Pattern.compile(
            "\\b(?:cv\\s*::\\s*)?cvtColor\\s*\\(\\s*" + IDENTIFIER + COMMA
                    + "(" + IDENTIFIER + ")" + COMMA + "(?:cv\\s*::\\s*)?COLOR_\\w+?2(\\w+)\\b"
                    + "|\\b(?:cv\\s*::\\s*)?inRange\\s*\\(\\s*(" + IDENTIFIER + ")" + COMMA
                    + "(?<lower>" + CALL + ")" + COMMA + "(?<upper>" + CALL + ")(?=\\s*,)"
                    + "|(?<![\\w.])(?<color>" + CALL + ")");
    private static final String BRACED_COLOR = "\\{\\s*" + TRIPLE + "(?:" + COMMA + NUMBER + ")?\\s*}";
    private static final String ARGUMENT = "(?:[^,(){};]++|\\([^()]*\\)|\\{[^{}]*})+";
    private static final Pattern BRACE_COLORS = Pattern.compile(
            "\\bcv\\s*::\\s*(?:circle|line|arrowedLine|rectangle)\\s*\\(\\s*"
                    + "(?:" + ARGUMENT + COMMA + "){3}(?<color>" + BRACED_COLOR + ")(?=\\s*[,)])"
                    + "|\\.\\s*at\\s*<\\s*cv\\s*::\\s*Vec3b\\s*>\\s*\\([^()]*\\)\\s*=\\s*"
                    + "(?<pixel>\\{\\s*" + TRIPLE + "\\s*})"
                    + "|\\bcv\\s*::\\s*Vec3b\\s*(?:[A-Za-z_]\\w*\\s*(?:=\\s*)?)?"
                    + "(?<vector>\\{\\s*" + TRIPLE + "\\s*})");

    private static final Pattern LITERALS = Pattern.compile(NUMBER);
    private static final Pattern NON_CODE = Pattern.compile(
            "R\"([^\\s()\\\\]{0,16})\\([\\s\\S]*?\\)\\1\""
                    + "|//(?:[^\\r\\n\\\\]|\\\\(?:\\r?\\n|[^\\r\\n]))*"
                    + "|/\\*[\\s\\S]*?(?:\\*/|\\z)"
                    + "|\"(?:\\\\[\\s\\S]|[^\"\\\\\\r\\n])*(?:\"|(?=\\r|\\n|\\z))"
                    + "|(?<![\\w])'(?:\\\\[\\s\\S]|[^'\\\\\\r\\n])*(?:'|(?=\\r|\\n|\\z))");

    enum Order {
        BGR, RGB, HSV, HSV_FULL, OTHER;

        static Order fromConversion(String target) {
            return switch (target) {
                case "BGR", "BGRA" -> BGR;
                case "RGB", "RGBA" -> RGB;
                case "HSV" -> HSV;
                case "HSV_FULL" -> HSV_FULL;
                default -> OTHER;
            };
        }
    }

    record Call(int start, Order order, Color color, List<MatchResult> channels) {
        int end() {
            return channels.getLast().end();
        }

        String replacement(CharSequence original, Color selected) {
            int[] values = switch (order) {
                case BGR -> new int[]{selected.getBlue(), selected.getGreen(), selected.getRed()};
                case RGB -> new int[]{selected.getRed(), selected.getGreen(), selected.getBlue()};
                case HSV, HSV_FULL -> {
                    float[] hsv = Color.RGBtoHSB(selected.getRed(), selected.getGreen(), selected.getBlue(), null);
                    int bins = order == Order.HSV ? 180 : 256;
                    yield new int[]{Math.min(bins - 1, Math.round(hsv[0] * bins)),
                            Math.round(hsv[1] * 255), Math.round(hsv[2] * 255)};
                }
                case OTHER -> throw new IllegalStateException("Unsupported color space");
            };
            StringBuilder text = new StringBuilder(original.subSequence(channels.getFirst().start(), end()));
            for (int i = values.length - 1; i >= 0; i--) {
                MatchResult channel = channels.get(i);
                int base = channels.getFirst().start();
                text.replace(channel.start() - base, channel.end() - base, Integer.toString(values[i]));
            }
            return text.toString();
        }
    }

    static List<Call> scan(CharSequence source) {
        StringBuilder masked = new StringBuilder(source);
        NON_CODE.matcher(source).results().forEach(match -> {
            for (int i = match.start(); i < match.end(); i++) {
                char c = masked.charAt(i);
                if (c != '\r' && c != '\n') masked.setCharAt(i, ' ');
            }
        });

        var calls = new ArrayList<Call>();
        var conversions = new HashMap<String, Order>();
        String code = masked.toString();
        Matcher event = EVENTS.matcher(code);
        while (event.find()) {
            if (event.group(1) != null) {
                conversions.put(event.group(1), Order.fromConversion(event.group(2)));
            } else if (event.group(3) != null) {
                String image = event.group(3);
                Order fallback = image.toLowerCase(Locale.ROOT).equals("hsv") ? Order.HSV : Order.BGR;
                Order order = conversions.getOrDefault(image, fallback);
                add(calls, code, event.start("lower"), event.end("lower"), order);
                add(calls, code, event.start("upper"), event.end("upper"), order);
            } else {
                add(calls, code, event.start("color"), event.end("color"), Order.BGR);
            }
        }
        Matcher braces = BRACE_COLORS.matcher(code);
        while (braces.find()) {
            for (String group : List.of("color", "pixel", "vector")) {
                if (braces.start(group) >= 0) {
                    add(calls, code, braces.start(group), braces.end(group), Order.BGR);
                }
            }
        }
        calls.sort(java.util.Comparator.comparingInt(Call::start));
        return List.copyOf(calls);
    }

    private static void add(List<Call> calls, CharSequence source, int start, int end, Order order) {
        if (source.charAt(start) == 'C') order = Order.RGB;
        if (order == Order.OTHER) return;
        int arguments = start;
        while (source.charAt(arguments) != '(' && source.charAt(arguments) != '{') arguments++;
        List<MatchResult> channels = LITERALS.matcher(source).region(arguments + 1, end).results().limit(3).toList();
        int[] values = new int[3];
        for (int i = 0; i < values.length; i++) {
            String literal = channels.get(i).group().replaceFirst("[fFlL]$", "");
            if (literal.matches("[+-]?0[0-9]+")) return;
            double number = Double.parseDouble(literal);
            int max = order == Order.HSV && i == 0 ? 179 : 255;
            if (!(number >= 0 && number <= max)) return;
            values[i] = (int) Math.round(number);
        }
        Color color = switch (order) {
            case RGB -> new Color(values[0], values[1], values[2]);
            case BGR -> new Color(values[2], values[1], values[0]);
            case HSV, HSV_FULL -> Color.getHSBColor(values[0] / (order == Order.HSV ? 180f : 256f),
                    values[1] / 255f, values[2] / 255f);
            case OTHER -> throw new IllegalStateException("Unsupported color space");
        };
        calls.add(new Call(start, order, color, channels));
    }
}

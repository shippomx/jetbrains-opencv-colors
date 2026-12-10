package opencv.colors;

import java.awt.Color;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

final class ColorCallsTest {
    public static void main(String[] args) throws Exception {
        String source = """
                // cv::Scalar(1,2,3)
                auto text = R"tag(CV_RGB(1,2,3))tag";
                auto macro = CV_RGB(255, 0, 0);
                auto scalar = cv::Scalar(0, /* green */ 0, 255, 17);
                cv::cvtColor(input, rgb, cv::COLOR_BGR2RGB);
                cv::inRange(rgb, cv::Scalar(255, 0, 0), cv::Scalar(255, 255, 255), mask);
                cv::inRange(hsv, cv::Scalar(0, 120, 70), cv::Scalar(10, 255, 255), mask);
                auto dynamic = cv::Scalar(value, 0, 0);
                auto invalid = CV_RGB(256, 0, 0);
                auto octal = CV_RGB(010, 0, 0);
                """;
        var calls = ColorCalls.scan(source);
        assert calls.stream().map(ColorCalls.Call::order).toList().equals(List.of(
                ColorCalls.Order.RGB, ColorCalls.Order.BGR, ColorCalls.Order.RGB, ColorCalls.Order.RGB,
                ColorCalls.Order.HSV, ColorCalls.Order.HSV)) : calls;
        assert calls.get(0).color().equals(Color.RED);
        assert calls.get(1).color().equals(Color.RED);
        assert calls.get(2).color().equals(Color.RED);
        assert calls.get(4).color().equals(new Color(70, 37, 37));
        assert calls.get(5).color().equals(new Color(255, 85, 0));
        assert calls.get(0).replacement(source, Color.BLUE).equals("0, 0, 255");
        assert calls.get(1).replacement(source, Color.BLUE).equals("255, /* green */ 0, 0");
        assert source.substring(calls.get(1).end()).startsWith(", 17)");
        assert calls.get(2).replacement(source, Color.BLUE).equals("0, 0, 255");
        assert calls.get(4).replacement(source, Color.BLUE).equals("120, 255, 255");

        var demo = Files.readString(Path.of("../25-segmentation-25-hsv-color/main.cpp"));
        assert ColorCalls.scan(demo).stream().filter(call -> call.order() == ColorCalls.Order.HSV).count() == 4;
        var demoBraces = ColorCalls.scan(demo).stream().filter(call -> demo.charAt(call.start()) == '{').toList();
        assert demoBraces.size() == 4 : demoBraces;
        assert demoBraces.getFirst().color().equals(new Color(230, 0, 0));
        assert demoBraces.getLast().replacement(demo, Color.BLUE).equals("255, 0, 0");
        String braces = "cv::line(image, cv::Point(1, 2), {3, 4}, {0, 0, 255}); "
                + "cv::Vec3b pixel{255, 0, 0}; int unrelated[] = {0, 0, 255};";
        assert ColorCalls.scan(braces).stream().map(ColorCalls.Call::color).toList().equals(List.of(Color.RED, Color.BLUE));
        String full = "cv::cvtColor(bgr, converted, cv::COLOR_BGR2HSV_FULL); "
                + "cv::inRange(converted, cv::Scalar(0,0,0), cv::Scalar(255,255,255), mask);";
        assert ColorCalls.scan(full).getLast().order() == ColorCalls.Order.HSV_FULL;
        assert ColorCalls.scan(full).getLast().replacement(full, Color.GREEN).equals("85,255,255");
    }
}

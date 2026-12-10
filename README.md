# OpenCV Colors for CLion

在 C/C++ 编辑器中，颜色参数旁显示可点击的行内色块。点击行内色块打开 CLion 取色器，确认后只替换前三个通道值，保留注释、换行和 `cv::Scalar` 的第四个参数。一次撤销可恢复原参数。

| 写法 | 预览和回写顺序 |
| --- | --- |
| `CV_RGB(255, 0, 0)` | RGB |
| `cv::Scalar(0, 0, 255)` | 默认 BGR |
| `cv::circle(..., {0, 0, 255}, ...)` 或 `image.at<cv::Vec3b>(...) = {0, 0, 255}` | BGR |
| `inRange(rgb, cv::Scalar(...), cv::Scalar(...), mask)` | 同文件前面的 `cvtColor(..., rgb, COLOR_BGR2RGB)` 决定 RGB 顺序 |
| `inRange(hsv, cv::Scalar(...), cv::Scalar(...), mask)` | 识别同文件中显式的 HSV / HSV_FULL 转换。缺少转换时，将名为 `hsv` 的输入视为标准 8 位 HSV |

`inRange` 的两个色块分别显示上下限各自代表的颜色。规则支持直接书写的十进制数值，颜色空间推断基于同文件的简单变量名和转换调用。变量通道、表达式、浮点图像的归一化 HSV、跨文件数据流均超出当前支持范围。

## 安装

在 CLion 2026.1 的 **Settings → Plugins → ⚙ → Install Plugin from Disk…** 选择 `build/opencv-colors.zip`，按提示重启。打开仓库的 `25-segmentation-25-hsv-color/main.cpp`，第 14 行应显示暗红和橙色两个阈值色块。

## 构建和测试

在 macOS 上使用 CLion 2026.1 自带的 JBR 构建，无需下载 Gradle 或 OpenCV。

```sh
./build.sh
```

脚本编译插件、运行颜色解析及回写测试，并生成 `build/opencv-colors.zip`。CLion 装在其他目录时，设置 `CLION_HOME` 为 `CLion.app/Contents` 的路径。

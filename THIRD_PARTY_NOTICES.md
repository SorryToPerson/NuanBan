# 第三方声明

暖伴长辈的非商业许可只覆盖项目权利人有权许可的部分。以下组件继续适用各自的条款。

- [Kotlin 标准库](https://github.com/JetBrains/kotlin) 2.2.20，Copyright JetBrains s.r.o. and Kotlin Programming Language contributors，采用 [Apache License 2.0](licenses/Apache-2.0.txt)。
- [JetBrains Java Annotations](https://github.com/JetBrains/java-annotations)，Copyright JetBrains s.r.o.，采用 [Apache License 2.0](licenses/Apache-2.0.txt)。
- [Gradle Wrapper](https://github.com/gradle/gradle) 8.14，Copyright the original authors。源码包保留了原启动脚本、Wrapper 和随附的 [Gradle 许可](licenses/Gradle-LICENSE.txt)及 [NOTICE](licenses/Gradle-NOTICE.txt)。构建时由 Wrapper 下载完整发行版。
- [Google ML Kit 中文文字识别](https://developers.google.com/ml-kit/vision/text-recognition/v2/android) `com.google.mlkit:text-recognition-chinese:16.0.1` 通过 Gradle 引入，模型随安装包提供。适用 [ML Kit 条款和隐私说明](https://developers.google.com/ml-kit/terms) 及其引用的条款。相关依赖适用各自许可。暖伴的合并清单移除了联网权限。
- [AndroidX](https://source.android.com/docs/setup/about/licenses) 相关组件采用 [Apache License 2.0](licenses/Apache-2.0.txt)，以各组件附带的声明为准。
- JUnit 和 Hamcrest 仅用于本地测试，由构建工具获取，不随家庭版 APK 分发。

普通话报时和内置关怀语音来自 Audio-CMN（2015），作者 Yue Tan、Nicolas Vion、Hugo Pierre Lopez。原录音目录 https://github.com/hugolpz/audio-cmn/tree/master/96k/hsk

选用 cmn-汉字.mp3 中的零、一、二、三、四、五、六、七、八、九、十、两、点、整、半、分、凌晨、早晨、上午、中午、下午、晚上、今天、月、日、星期日。项目裁剪录音（含截取「星期」）、滤波、均衡音量、调整语速并重采样为 22.05 kHz 单声道 PCM，运行时拼接播报。

关怀提醒另选用手、机、快、没、电、啦、请、冲、修、西、一下、吧、该、吃、饭、药、提醒、记得、喝、水、睡觉、起床。以同样方式剪辑和拼接，部分使用同音字读音。「充电」使用「冲」「电」，「休息」使用「修」「西」。

这些录音和音频改编继续按 CC BY-SA 4.0（署名－相同方式共享）许可，独立于项目的非商业条款。许可说明 https://creativecommons.org/licenses/by-sa/4.0/ ，[全文](licenses/CC-BY-SA-4.0.txt)。

家庭自行添加的照片和声音由原权利人保留权利，未随源码或安装包分发。请在取得同意后录制和使用。

抖音、红果短剧、微信及 vivo 等名称与商标归相应权利人所有。暖伴长辈与上述品牌没有合作或隶属关系。应用运行时从手机读取已安装应用的图标，仓库不附带这些应用或视频内容。示例图片为模拟器截图，使用项目内的占位图。首页山水插画由本项目使用图像生成工具制作。

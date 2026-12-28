# 暖伴长辈 0.7.2

**[下载 Android 安装包](https://github.com/SorryToPerson/NuanBan/releases/download/v0.7.2/NuanBan-0.7.2.apk)** · [仓库内的同一份 APK](https://raw.githubusercontent.com/SorryToPerson/NuanBan/v0.7.2/releases/0.7.2/NuanBan-0.7.2.apk) · [安装与恢复指南](https://github.com/SorryToPerson/NuanBan/blob/v0.7.2/docs/vivo.md)

Android 8.0 及以上，46.6 MiB。给家人安装只需下载 `NuanBan-0.7.2.apk`。

## 两个可选功能，默认都关闭

长按首页时钟 3 秒进入「家人设置」。可直接覆盖相同签名的旧版，升级后无需重新配置，也没有新增权限。

- **长辈首页 → 显示音量调节**。点减号、加号调节媒体音量，每次一档。蓝条显示当前音量，喇叭带叉号表示静音。视频、报时和提醒共用媒体音量，铃声与通话音量保持不变。
- **视频防误触 → 回家时尝试暂停播放**。从已添加的视频应用点黄色房子回家，若媒体依然在播放，暖伴会尝试暂停一次。部分播放器不响应，系统也可能把暂停指令交给其他播放器。这项功能不会清理后台进程。

<img src="https://raw.githubusercontent.com/SorryToPerson/NuanBan/v0.7.2/docs/home-volume.png" width="240" alt="首页音量按钮和指针表盘">

## 给长辈设置一部好用的手机

| 想做什么 | 家人可以这样设置 |
| --- | --- |
| 用指针看时间 | 在「长辈首页 → 首页时钟」选指针表盘或数字时钟。轻点时钟听时间，轻点日期听星期。 |
| 只看熟悉的图标 | 在「长辈首页」关闭操作文字。可保留常用应用，也可只留下亲人头像。 |
| 上下滑动看视频 | 在「只滑动应用」里选择本机应用，如抖音或红果短剧。可先试用再添加，数量不限。入口多时可上下滚动，微信独立设置。 |
| 帮忙登录或选剧 | 临时解除保护 5 分钟。操作后可以提前恢复，看到黄色房子再把手机交给长辈。 |
| 点头像联系家人 | 在「日常关怀 → 亲人通话」设置最多 3 位亲人。手机拨号、微信语音和微信视频可独立开关。微信需先设为星标朋友，填写唯一备注并检查联系人。 |
| 听时间和提醒 | 在「整点报时」选择时段，在「日常关怀」设置定时语音、家人录音、低电量、久看提醒和分时音量。 |

## 安装与升级

1. 相同签名的旧版可直接覆盖安装，保留原有设置。若提示签名不一致，请先核实来源，避免卸载丢失本机资料。
2. 初次使用先在原桌面打开暖伴，和长辈一起试滑。征得长辈同意后，手动开启「暖伴长辈防误触」。确认能翻页、回家、接听电话，再按需设为默认桌面。
3. **看不到黄色房子时，按未开启保护处理。** 仅建议添加支持竖屏上下翻页的应用。连续过快滑动可能遗漏翻页，广告、弹窗及不同微信版本的表现可能有差异。请先在长辈的手机上试用。

暖伴安装包没有联网权限。亲人资料和录音保存在本机。微信通话助手单独授权，可选的本机画面识别仅支持 Android 14 及以上，默认关闭。

## 核对安装包

包名 `family.care`，版本号 `0.7.2`，版本代码 `15`。[下载 SHA256SUMS](https://github.com/SorryToPerson/NuanBan/releases/download/v0.7.2/SHA256SUMS) 后，可在同一目录执行 `shasum -a 256 -c SHA256SUMS`。

```text
4419bb0395eb9c8645f768d807f266f1031fce2e68664fd623c3e5cdc474a950  NuanBan-0.7.2.apk
```

[完整功能与截图](https://github.com/SorryToPerson/NuanBan/tree/v0.7.2#readme) · [公益非商业许可](https://github.com/SorryToPerson/NuanBan/blob/v0.7.2/LICENSE) · [第三方声明](https://github.com/SorryToPerson/NuanBan/blob/v0.7.2/THIRD_PARTY_NOTICES.md)

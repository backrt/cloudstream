# CloudStream 的 GenTV GHCP 1 适配

本分支把 CloudStream 作为独立 Android TV App 接入 GenTV 的 GHCP 1 桌面内容协议。

- 宿主声明 `mediaGrid` 时显示最多 9 条继续观看内容，否则回退为最多 6 条的 `media_row`。
- 条目包含影片名、剧集信息、播放进度和本地已准备好的封面；没有历史时返回不可点击的提示卡。
- 点击条目后，GenTV 只传递带 HMAC 的继续观看 ID。CloudStream 验证当前资料与签名后，复用现有的 `cloudstreamcontinuewatching://` 恢复播放流程。
- 图片由 `content://<包名>.gentv.images/cover/...` 提供。主页请求不联网；海报在后台缩放为最多 600 px、2 MiB 以下的 JPEG，准备完成后通知 GenTV 刷新。
- 快照标记为 `personal`。用户在 GenTV 的“桌面内容 / Gen扩展”页面授权，CloudStream 不增加第二个开关。
- 应用 APK 的自更新入口、后台检查和安装权限已移除；应用版本由 GenTV 插件目录或 GitHub Release 提供。内容源插件仍可在 CloudStream 内更新。

## 启用与验收

1. 安装包含 GHCP 1 的 GenTV 和此分支构建的 CloudStream。
2. 在 GenTV 的“桌面内容 / Gen扩展”中允许 CloudStream，并把图标放在首页第一行。
3. 在 CloudStream 中新看几部电影和剧集后返回首页；聚焦图标，逐张核对封面与播放进度。
4. 按上进入内容，选择条目并按 OK，确认打开对应影片并恢复播放。
5. 用 `adb logcat -s GentvHomeContent` 排查快照问题。首页服务和封面 Provider 都校验实际调用 UID。

调用 UID 必须大于 0，且只对应一个非空包名。应用必须已启用且未声明 `sharedUserId`。基础校验通过后，原版包 `com.gentv.tv` 可直接访问，以兼容会隐藏桌面 Activity 的电视 ROM。

其他包依次查询 `ACTION_MAIN` 搭配 `android.intent.category.HOME`、`android.intent.category.COMMON_HOME`、`android.intent.category.HOME.CC`。任一查询返回同包、已导出的 Activity 即可继续检查组件状态。系统显式启用组件时通过，组件处于默认状态时采用清单中的启用值。符合这些条件的非默认桌面也可访问。

GHCP 1 需要 Android 5.0 或更高版本。旧版 GenTV 未声明 `mediaGrid` 时不会收到未知模板。

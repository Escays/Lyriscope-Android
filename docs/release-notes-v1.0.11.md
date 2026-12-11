## 更新内容

### 适配
- 适配 Spotify `9.2.8.2987`：歌词卡片、全屏歌词、卡片排序、专辑图下方内联歌词、原生 TrackV4 ISRC 提取与原生跟唱（SingAlong）

### 新增
- 纯色背景新增「Spotify 原版」取色方案，全屏歌词页同步还原原版上深下浅渐变
- 「设置 → 歌词屏幕 → 歌词页面布局」新增「专辑图下方显示歌词」开关，无需重启 Spotify 即时生效
- 歌词页拖动进度条时实时显示当前拖动时间

### 调整
- 重做跟唱按钮交互：点击「跟唱」直接开关，开启后按钮向右展开并分出原版样式小喇叭，点小喇叭切换人声大小；进入跟唱时的背景变暗比例已贴近原版，不再过黑
- 歌词页播控移除「紧凑靠右」，改为「原版布局」（长进度条、两端下方显示时间、居中原版尺寸播放键）
- 缩小播放页歌词卡片顶部留白并收紧行距，单屏显示更多内容
- 设置页「背景与效果」预览在选「跟随封面」或「Spotify 原版」时跟随当前播放歌曲实时变色；选「纯色」背景时隐藏亮度、模糊、纹理、减弱动态效果等不生效的选项
- 模块包名改为 `io.github.escays.lyriscope` 以对接 LSPosed 模块仓库

### 优化与修复
- 去掉后台和息屏时的 250ms 定时轮询，改为按可见性与播放状态事件驱动，减少后台唤醒与耗电
- 为注音与内置 WebView 补上 `onRenderProcessGone` 恢复逻辑，避免 WebView 渲染进程被系统回收时连带闪退 Spotify
- 歌词内存缓存改为 250 首 LRU 上限，避免长期挂后台缓慢涨内存

### 安装说明
- 本版因适配 LSPosed 模块仓库更换了包名（`io.github.escays.lyriscope`），**从旧版升级请先卸载旧模块**，安装 `Lyriscope-Module-v1.0.11.apk` 后在 LSPosed 重新勾选 Spotify 作用域，强停 Spotify 再打开即可。

---

## English

### Compatibility
- Added full support for Spotify `9.2.8.2987` (player card, full lyrics page, card order, inline lyrics, native TrackV4 ISRC, and native SingAlong).

### Added
- **Spotify Original** solid color extraction with a top-dark to bottom-light gradient on the full lyrics screen.
- **Show lyrics below artwork** toggle in *Settings → Lyrics screen → Lyrics page layout* (applies immediately without restarting Spotify).
- Live timestamp preview while scrubbing the seekbar.

### Changed
- **SingAlong** pill now toggles on/off directly and splits out a native-style speaker button to switch vocal volume; SingAlong background dimming is calibrated to match stock Spotify without crushing to black.
- Replaced the compact-right transport bar with **Native Layout** (full-width seekbar, timestamps underneath both ends, centered stock-sized play/pause button).
- Reduced top inset and line spacing on the player lyrics card.
- *Background & Effects* live preview now follows the currently playing track's color for Cover-Auto and Spotify Original; dynamic-only controls (brightness, blur, texture, reduce motion) are hidden in Solid mode.
- Changed module package ID to `io.github.escays.lyriscope` for the LSPosed Modules Repo.

### Fixes & Performance
- Removed the 250ms background/paused polling timer in favor of visibility/playback event-driven ticks.
- Added `onRenderProcessGone` recovery to WebViews so low-memory WebView kills don't crash Spotify.
- Capped the in-memory lyrics cache to 250 tracks (LRU).

> **Note:** Because the package ID changed to `io.github.escays.lyriscope`, uninstall older versions before installing `Lyriscope-Module-v1.0.11.apk`, re-enable the Spotify scope in LSPosed, and force-stop Spotify.

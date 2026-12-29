# 大肥鱼阅读 3.1.0 验证记录

日期：2026-12-28

## 改动摘要

1. 新增本地阅读统计：`ReadingStatsStore` 按书保存 `filesDir/stats/v1/<bookId>.json`，记录每日阅读桶、总时长、读完状态与手动覆盖。
2. 新增 `ReadingTimeTracker`：只统计 PDF / EPUB 阅读界面的前台有效时间；每 15 秒结算、30 秒落盘、5 分钟空闲截断；跨午夜按本地日期拆分。
3. `ReaderController` 接入统计：打开书开始计时、离开/后台/锁屏暂停并结算，进入统计页、从统计页打开书返回统计页、删除书清除统计。
4. 新增 `ReadingStatsScreen` 统计页：累计阅读、已读完本数、阅读天数、日均、连续天数、本周/本月柱状图、当月阅读日历、每本书时长列表、筛选与读完操作、空状态/加载骨架/失败提示。
5. 书架顶栏新增“阅读统计”图标；更多菜单增加同名入口；书籍管理弹窗新增“标记为读完 / 取消读完”。
6. 版本升级为 `3.1.0`（versionCode 34）；README 增加 3.1.0 更新说明。

## 构建与 JVM 验证

环境：Windows，JDK 23（Gradle 运行），`GRADLE_USER_HOME=.gradle-user`。

- `./gradlew.bat :app:testDebugUnitTest`：`BUILD SUCCESSFUL`。
  - JVM 测试 185 项，0 failures、0 errors、0 skipped（34 个测试类）。
  - 本版新增 44 项：`ReadingStatsFormatTest`、`ReadingStatsMathTest`、`ReadingChartMathTest`、`ReadingStatsCodecTest`、`ReadingTimeTrackerTest`、`ReadingStatsStoreTest`、`FinishedBookTest`。
- `./gradlew.bat :app:assembleDebug`：`BUILD SUCCESSFUL`；生成 `app/build/outputs/apk/debug/app-debug.apk`（31,863,163 字节）。
- `./gradlew.bat :app:assembleDebugAndroidTest`：`BUILD SUCCESSFUL`；本版新增的 Android 专项测试全部编译通过。
- `./gradlew.bat :app:lintDebug`：`BUILD SUCCESSFUL`，0 errors、94 warnings、1 hint。
  - 说明：仓库当前被忽略的 `local.properties` 使用未转义的 Windows/Unicode 路径，直接运行 lint 会报既有 `PropertyEscape` 错误；验证时临时清空该文件并通过 `ANDROID_HOME` 指向项目 `.toolchain/android-sdk`，运行后已恢复原文件。未修改该错误对应的应用代码。

## Android 专项测试

新增 5 个测试类、22 个测试方法，已编译进 `app-debug-androidTest.apk`：

- `ReadingStatsControllerTest`（5，含后台打开书不计时）
- `ReadingStatsComponentsTest`（3）
- `ReadingStatsScreenTest`（9，含 1.3x 字体缩放）
- `ReadingStatsEntryTest`（3）
- `ReadingStatsNavigationTest`（2）

已在 Android 15（API 35）Pixel Tablet AVD（`TwinLeafTablet_API35`，2560×1600，320dpi，Android Emulator 37.3.10）上执行上述 5 个测试类共 22 项，全部通过（0 failures、0 errors）。以下人眼观察/手工验收项仍保持未勾选。

## 真机 / 模拟器验收清单

- [ ] 打开 PDF 读 3 分钟 → 返回统计页显示约 3 分钟。
- [ ] 打开 EPUB 读 2 分钟 → 该书时长增加。
- [ ] 阅读中按 Home 键 2 分钟 → 不计入；返回后继续计时。
- [ ] 阅读中锁屏 2 分钟 → 不计入。
- [ ] 停留在一页 6 分钟不操作 → 最多计 5 分钟；触摸后重新计时。
- [ ] 读到最后一页且已读 ≥ 60 秒 → 已读完 +1。
- [ ] 跳页到最后一页且不足 60 秒 → 不自动读完；手动标记可 +1。
- [ ] 删除一本书 → 该书从列表消失，总时长和读完数减少。
- [ ] 打开无限笔记 10 分钟 → 统计不增加。
- [ ] 深色/浅色切换、横竖屏切换 → 页面正常。
- [ ] 阅读时翻页、书写、滚动无可感知卡顿；统计写入不影响帧率。
- [ ] 统计页加载 < 300ms（典型书库）；月柱图无掉帧。
- [ ] 统计文件损坏（手动改坏）→ 应用不崩溃，显示重新开始提示。
- [ ] 书架统计图标/更多菜单进入统计页；返回回书架。
- [ ] 从统计页打开书再返回 → 回到统计页，筛选与滚动位置保留。
- [ ] 自动/手动“读完”状态、每本书时长与总时长在重启应用后保持。

## 已知限制

- 统计只保存在本机，不参与 OneDrive 同步；删除书会删除对应统计。
- 旧版本没有阅读时长数据，升级后从 0 开始；仅有 100% 进度的书会回填“已读完”。
- 实体设备 / 模拟器上的计时、后台暂停、空闲截断、跨午夜、Compose 交互与性能表现尚待上述真机验收。

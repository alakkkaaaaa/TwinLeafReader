# 阅读统计（Reading Stats）产品与 UI/UX 设计

- 状态：待评审
- 目标版本：3.1.0（versionCode 34）
- 日期：2026-12-06
- 适用应用：大肥鱼阅读 / TwinLeafReader
- 设计稿：`docs/superpowers/specs/assets/reading-stats-a.html`（方案 A，可交互 HTML）
- 相关代码：`ReaderController.kt`、`TwinLeafApp.kt`、`LibraryScreen.kt`、`LibraryRepository.kt`

## 1. 摘要

新增一个本地优先的“阅读统计”页，模仿微信读书的阅读时长页，但只使用本机数据，不做社交排行、不做云端统计。

页面回答四个问题：

1. 我一共读了多久？
2. 我读完了多少本书？
3. 我每天读了多久（本周 / 本月柱状图 + 月历）？
4. 每本书分别读了多久？

阅读时长在 PDF / EPUB 阅读界面内自动累计；无限笔记（`format=NOTE`）不计入。统计按书保存在应用私有目录，采用“每本书一个 JSON 文件”的方式，删除书时对应统计一并删除。旧版本没有时长数据，升级后从 0 开始累计；“已读完”会按原有进度回填一次。

## 2. 背景与问题

当前书架只显示每本书的百分比进度和“最后打开时间”，用户无法知道：

- 自己在这本书上投入了多少时间；
- 累计阅读了多久、平均每天读多久；
- 哪些书真正读完了；
- 阅读时间在周/月维度上的分布。

微信读书的“阅读时长”页提供了类似信息，但它是账号 + 云端 + 社交体系。本项目是本地优先的 Android 平板阅读器，没有账号体系，也没有文字批注/划线，因此不能照搬“笔记数”“读书排行榜”“超过 xx% 读者”等能力。

本设计只做能在本机准确、可解释地计算出来的指标。

## 3. 目标与非目标

### 3.1 目标

- 自动记录 PDF / EPUB 的有效阅读时长，精确到分钟展示。
- 提供总时长、读完本数、阅读天数、日均时长、连续阅读天数。
- 提供本周 / 本月每日柱状图与当月阅读日历。
- 提供按累计时长排序的“每本书”列表，显示进度和读完状态。
- 允许手动标记 / 取消“读完”，并让自动判定可被手动覆盖。
- 统计入口清楚，页面在平板横屏、竖屏和深色模式下都可用。
- 计时对翻页、书写、滚动性能无可感知影响；统计文件读写不阻塞主线程。

### 3.2 非目标

- 不做笔记数统计。本应用没有文字批注/划线；无限画布笔记不算“读书笔记”，PDF 手写笔迹也不单独计数。
- 不做社交排行榜、好友对比、“超过 xx% 读者”等需要服务端数据的功能。
- 不做阅读目标、每日提醒、阅读打卡、成就徽章。
- 不做阅读时长的 OneDrive 同步（二期再评估）。
- 不做按页、按章节的时长明细。
- 不做统计导出、分享图片。
- 不做历史月份浏览；v1 只展示当前周、当前月。后续可单独加“月度回顾”。
- 不记录无限笔记的编辑时长。
- 不修改原始 PDF / EPUB 文件。

### 3.3 反目标（做了就算失败）

- 把书架停留、加载页、后台、锁屏时间算进阅读时长。
- 用户离开阅读界面后仍持续累计。
- 统计写入导致翻页掉帧、书写延迟或明显耗电。
- 把“打开到最后一页”直接当成读完，不考虑实际阅读。
- 为了“好看”编造社交对比或虚构数据。
- 统计页在无数据时崩溃、白屏或显示 `NaN` / `Infinity`。

## 4. 方案选择

### 4.1 已选：A. 本地日汇总 + 独立统计页

- 每本书一个本地统计文件，保存总时长、按天分钟桶、读完状态。
- `ReaderController` 统一管理阅读会话的开始、暂停、结束和空闲判定。
- 新增独立 `ReadingStatsScreen`，从书架右上角进入。
- 统计页直接聚合本地桶，计算总时长、周/月柱状图、阅读天数、日均、连续天数。

优点：改动集中、写入量小、无同步冲突、离线可用、隐私最好。
代价：只在本机；旧版本历史时长从 0 开始；删除书会删除对应统计。

### 4.2 未选：B. 会话日志 + 动态聚合

每次阅读记录“开始—结束”会话，统计页动态聚合。优点是未来可做单次时长、热力图和异常修正；缺点是数据持续增长、需要压缩和迁移，首版复杂度明显更高。本设计用“每日桶”已经能覆盖当前所有指标，因此不选。

### 4.3 未选：C. 接入 OneDrive 跨设备统计

在 A 基础上增加同步分片、冲突合并和重复计时处理。优点是跨设备一致；缺点是同步协议升级、测试面大，而且阅读时长是高频写入数据，冲突合并容易产生重复。放到二期，本期明确不做。

## 5. 统计口径

所有“天”均指设备本地时区的自然日（00:00—24:00）。周从周一开始。

| 指标 | 定义 | 说明 |
| --- | --- | --- |
| 有效阅读时长 | PDF / EPUB 阅读界面处于前台、屏幕点亮、且未超过空闲阈值的时长 | 不含书架、加载页、错误页、无限笔记、后台、锁屏 |
| 累计阅读时长 | 所有非 NOTE 书籍的有效阅读时长之和 | 删除书后对应时长一并删除 |
| 每本书阅读时长 | 该书所有有效阅读时长之和 | 列表按此降序 |
| 已读完 | `finished=true` 的非 NOTE 书籍数量 | 自动或手动 |
| 阅读天数 | 有 ≥ 1 分钟有效阅读的本地日期数量 | 不足 1 分钟不计 |
| 日均时长 | 累计阅读时长 ÷ 阅读天数 | 阅读天数为 0 时显示“—”，不显示 0 分钟 |
| 连续阅读 | 从今天（今天无阅读则从昨天）向前，连续满足“≥1 分钟”的天数 | 今天还没读不会立刻清零 |
| 本周 | 本周一 00:00 至当前时刻 | 周一为一周起点 |
| 本月 | 当月 1 日 00:00 至当前时刻 | 月历固定显示当前月 |
| 已读完的自动判定 | 阅读进度 ≥ 99.9% 且该书累计有效阅读 ≥ 60 秒 | 手动标记优先 |
| 有效阅读门槛 | 单日累计 ≥ 60 秒才计入“阅读天数” | 柱状图仍显示实际分钟 |

### 5.1 时间格式

| 场景 | 格式 | 示例 |
| --- | --- | --- |
| 累计 / 单本 ≥ 1 小时 | `X 小时 Y 分` | `42 小时 18 分` |
| 累计 / 单本 < 1 小时 | `X 分钟` | `42 分钟` |
| 不足 1 分钟 | `不到 1 分钟` | `不到 1 分钟` |
| 无记录 | `—` | `—` |
| 柱状图数值 | `Xm` | `32m` |
| 日均 | `X 分钟` | `29 分钟` |

分钟向下取整；小时和分钟都不做四舍五入到“小时”。总时长恰好 60 分钟显示 `1 小时 0 分`。

## 6. 阅读计时规格

### 6.1 计时状态机

```
Idle ──open PDF/EPUB──▶ Reading ──background / leave / screen off──▶ Paused
  ▲                        │                                           │
  └────close / Note────────┘◀──────────────── resume ─────────────────┘

Reading 内部：
  activeUntil = lastInteraction + 5 分钟
  超过 activeUntil 后不再累计，直到下一次触摸/翻页/滚动
```

- 只有 `ReaderState.Ready` 的 PDF / EPUB 会进入 `Reading`。
- `ReaderState.Note`、`Shelf`、`Loading`、`Error`、`Stats` 都不计时。
- 打开新书前先结算并落盘上一本书；同一时刻最多只有一个活动书籍。
- 从阅读页返回书架、打开统计页、打开另一本书、Activity 进入后台，都必须先 `pause + flush`。

### 6.2 事件来源

计时器需要知道“用户还在阅读”：

| 事件 | 来源 | 作用 |
| --- | --- | --- |
| 进入 PDF / EPUB | `ReaderController` 状态变为 `ReaderState.Ready` | `start(bookId)` |
| 离开阅读 | `closeBook()`、返回书架、打开另一本、打开统计 | `stop()` 或 `pause()` |
| App 前后台 | Activity `ON_RESUME` / `ON_PAUSE`，由 `TwinLeafApp` 观察 | `resume()` / `pause()` |
| 触摸 / 滑动 / 书写 | 阅读根布局的 `pointerInput` 观察所有 pointer 事件 | `noteInteraction()` |
| 翻页 / 滚动 / 跳页 | `savePdfPosition`、`savePdfScroll`、`saveEpubPosition` | `noteInteraction()` |
| 硬件按键 / 触控板 | 最终会触发位置保存；不单独拦截 | 通过位置保存重置空闲 |

不在 `MainActivity.dispatchTouchEvent` 里做全局埋点，避免影响书架和输入法；只在阅读状态下的根布局观察 pointer 事件，且不消费事件。

### 6.3 计时算法

常量：

```kotlin
private const val TICK_MS = 15_000L        // 每 15 秒结算一次
private const val FLUSH_MS = 30_000L       // 每累计 30 秒写一次盘
private const val IDLE_TIMEOUT_MS = 300_000L // 5 分钟无交互进入空闲
```

核心状态：

```kotlin
private var bookId: String? = null
private var running = false
private var lastAccountedElapsed = 0L
private var lastAccountedWall = 0L
private var activeUntilElapsed = 0L
private var unflushedMs = 0L
```

伪代码：

```text
start(id):
  account(nowElapsed)
  bookId = id
  lastAccountedElapsed = nowElapsed
  lastAccountedWall = nowWall
  activeUntilElapsed = nowElapsed + IDLE
  running = true

noteInteraction():
  if !running: return
  now = nowElapsed
  account(now)
  if now > activeUntilElapsed:
      // 已经空闲超时，丢弃空闲段，从现在重新开始
      lastAccountedElapsed = now
      lastAccountedWall = nowWall
  activeUntilElapsed = now + IDLE

tick():
  if !running: return
  account(nowElapsed)
  if unflushedMs >= FLUSH: flush()

account(now):
  end = min(now, activeUntilElapsed)
  if end <= lastAccountedElapsed: return
  delta = end - lastAccountedElapsed
  wallStart = lastAccountedWall
  wallEnd = wallStart + delta
  addSegment(bookId, delta, wallStart, wallEnd)
  lastAccountedElapsed = end
  lastAccountedWall = wallEnd
  unflushedMs += delta

pause():
  account(nowElapsed)
  running = false
  flush()

resume():
  lastAccountedElapsed = nowElapsed
  lastAccountedWall = nowWall
  activeUntilElapsed = nowElapsed + IDLE
  running = true

stop():
  account(nowElapsed)
  flush()
  running = false
  bookId = null
  unflushedMs = 0
```

要点：

- 时长使用 `SystemClock.elapsedRealtime()` 计算，不受用户改系统时间影响；日期归属使用 `System.currentTimeMillis()` + 本地时区。
- `wallEnd = wallStart + delta` 而不是重新读墙钟，这样时钟跳变不会改变已累计时长；代价是改时钟后当天的日期归属可能短暂偏差，总时长仍然正确。
- 每个 `account` 段的 `[wallStart, wallEnd)` 如果跨过本地午夜，按墙钟比例拆成两个日期桶。
- 空闲超过 5 分钟后，`account` 最多只结算到 `activeUntil`；下一次交互不会补算空闲段。
- 单次 `account` 的 `delta` 上限为 `IDLE_TIMEOUT_MS`，防止设备休眠/调度延迟造成超长段。
- 计时器运行在 Main 线程的协程里，每 15 秒一次；不在每帧做任何工作。
- 写入在 IO 线程，使用 `AtomicFile`；Main 线程只更新内存快照。

### 6.4 跨天拆分

```text
输入：deltaMs, wallStart, wallEnd
如果 localDate(wallStart) == localDate(wallEnd):
    days[date] += deltaMs
否则:
    midnight = 次日 00:00 的 epoch millis
    before = clamp(midnight - wallStart, 0, deltaMs)
    after = deltaMs - before
    days[date(wallStart)] += before
    days[date(wallEnd)] += after
```

时钟异常（`wallEnd <= wallStart` 或计算结果为负）时，把整段计入当前本地日期，并记录一次内部日志，不抛出异常。

### 6.5 写入策略

- 每累计 30 秒有效时长，或在 `pause` / `stop` / App 进入后台时，提交一次。
- 提交时只写当前书对应的 JSON 文件，使用 `AtomicFile`；文件通常小于 10 KB。
- Store 尚未加载完成时：tracker 先在内存累计，flush 延迟；store `ready` 后合并并写盘。任何情况下都不能用空记录覆盖已有统计文件。
- 打开书时不需要等待统计加载；统计加载失败也不阻塞阅读。完成状态和旧数据在 store ready 后补算。
- 写入失败：保留内存中的脏数据，下一次提交重试；在统计页底部显示非阻塞提示“部分阅读时长尚未保存”，提供“重试”。
- 进程被系统杀死最多丢失最近 30 秒；统计不是账本，可接受。
- 统计页加载时若文件损坏：尝试 `.bak`；仍失败则把坏文件改名为 `.corrupt-<timestamp>`，以空统计继续，并在页面显示一次“部分统计记录读取失败，已重新开始记录”。

### 6.6 与现有代码的接入点

| 文件 | 改动 |
| --- | --- |
| 新增 `stats/ReadingTimeTracker.kt` | 状态机、空闲判定、跨天拆分；时钟可注入以便 JVM 测试 |
| 新增 `stats/ReadingStatsStore.kt` | 每本书 JSON 的读写、内存缓存、聚合快照、删除、回填 |
| 新增 `stats/ReadingStatsModels.kt` | `BookReadingStats`、`ReadingStatsSnapshot`、`DayReading`、`ReadingStatsCodec` |
| 新增 `ui/ReadingStatsScreen.kt` | 统计页 Compose UI |
| 新增 `ui/components/ReadingBarChart.kt` | 周/月柱状图，Canvas 或 Row 实现，不引入图表库 |
| 新增 `ui/components/ReadingHeatmap.kt` | 月历热力图 |
| `ReaderController.kt` | 创建 tracker / store；`ReaderState.Stats`；start/pause/stop；打开统计；从统计打开书并返回统计；删除书后调用统计删除 |
| `TwinLeafApp.kt` | 渲染 `ReaderState.Stats`；Activity 生命周期观察；阅读状态下的 pointer 观察；`shelfVisible` 包含 Stats |
| `LibraryScreen.kt` | 顶栏增加统计入口；更多菜单增加“阅读统计” |
| `LibraryRepository.kt` | 不需要改书 JSON 结构；`remove` 的调用方负责统计删除 |
| `BookManagementDialog.kt` | 增加“标记为读完 / 取消读完”入口（与统计页共用 store） |
| `AndroidManifest.xml` | 不需要新增权限 |

`ReaderController` 增加：

```kotlin
var stats: ReadingStatsSnapshot by mutableStateOf(...)
var statsLoading: Boolean by mutableStateOf(true)
var statsError: String? by mutableStateOf(null)

fun openStats()
fun closeStats()
fun openFromStats(record: LibraryBook) // 返回时回到 Stats
fun onAppForeground()
fun onAppBackground()
fun noteInteraction()
fun markFinished(bookId: String, finished: Boolean)
fun retryStatsWrite()
```

统计页和书籍管理弹窗共用同一个 `markFinished` 回调：`TwinLeafApp` 把 `controller::markFinished` 传给 `LibraryScreen`，后者再传给 `BookManagementDialog`。不要让弹窗自己创建第二个 `ReadingStatsStore`，否则缓存会不同步。

`ReaderState` 增加：

```kotlin
data object Stats : ReaderState
```

`TwinLeafApp` 的返回逻辑：

- `Ready` / `Note` / `Loading` → 关闭当前书，回到 `returnState`（从统计打开则回统计，否则回书架）。
- `Stats` → 回书架。
- `Error` → 回书架。

### 6.7 性能与功耗

- 计时器每 15 秒一次轻量算术，不分配列表，不读文件。
- 统计写入每 30 秒一次，单文件、小体积、IO 线程。
- 统计页聚合在 IO 线程完成；典型 200 本书、每本 365 天桶的极端情况也应 < 300ms。若聚合超过 300ms，页面先显示骨架屏，不阻塞阅读。
- 图表最多 31 根柱，使用 Compose Canvas，避免每帧创建对象。
- 不在 `onDraw` / 每帧回调里更新统计。

## 7. 读完判定

### 7.1 自动判定

满足以下全部条件时自动标记读完：

1. 书籍格式为 PDF 或 EPUB（非 NOTE）；
2. 最新阅读进度 `progress >= 0.999f`；
3. 该书累计有效阅读时长 `>= 60_000 ms`；
4. 用户没有手动“取消读完”的覆盖记录（`finishOverride != false`）。

PDF 的 `progress` 在最后一页为 1.0；EPUB 横屏在最后一章最后一跨页为 1.0，竖屏滚动到章节末尾为 1.0。0.999 阈值用于容忍分页舍入。

评估时机：

- 每次 `savePdfPosition` / `savePdfScroll` / `saveEpubPosition` 更新进度后；
- `stop()` 关闭书籍前，用最新进度再评估一次；
- 如果打开时就在最后一页、之后没有翻页，`stop()` 也能正确标记；
- 自动标记需要该书累计有效阅读 ≥ 60 秒，因此不会因为“刚打开就到最后一页”立即误判。

只“跳页到最后一页”但阅读不足 60 秒的书不会被自动标记，避免误判；用户可以手动标记。

### 7.2 手动覆盖

- 手动“标记为读完”：`finished=true`，`finishedAt=now`，`finishOverride=true`。
- 手动“取消读完”：`finished=false`，`finishedAt=null`，`finishOverride=false`。
- 自动标记：`finished=true`，`finishedAt=now`，`finishOverride=null`。
- 手动取消后，即使进度仍在 100%，也不会再次自动标记；除非用户再次手动标记。
- 手动标记优先于自动判定，避免“取消后立刻被重新标记”。

### 7.3 回填

每次启动、书库加载成功后执行一次幂等回填；不是只跑一次的迁移。对书架中所有非 NOTE 且 `progress >= 0.999f`、尚无统计文件的书：

- 创建统计文件；
- `finished=true`，`finishedAt=book.lastOpenedAt`（无效时用当前时间），`finishOverride=null`；
- `totalMs=0`，`days={}`。

这样老用户打开统计页不会看到“读完 0 本”，也不会凭空得到阅读时长；后来通过 OneDrive 或文件导入进来的 100% 进度书也会被补上“读完”状态。已经有统计文件的书不会被重复回填，用户手动“取消读完”后也不会被重新标记。

## 8. 数据模型

### 8.1 文件布局

```text
filesDir/
  stats/
    v1/
      <bookId>.json      // 每本非 NOTE 书一个文件
```

- `bookId` 为现有 `LibraryBook.id`（SHA-256 十六进制或 UUID），可直接作为文件名。
- 不使用 SharedPreferences，避免与书库 JSON 的频繁写入混在一起。
- 每本书独立文件，活跃书写入只影响当前书，删除书时删文件即可。

### 8.2 JSON Schema（v1）

```json
{
  "version": 1,
  "bookId": "9f2c...",
  "totalMs": 22320000,
  "days": {
    "2026-12-01": 1920000,
    "2026-12-02": 2400000,
    "2026-12-05": 3600000
  },
  "lastReadAt": 1799999999999,
  "finished": true,
  "finishedAt": 1799999999999,
  "finishOverride": null
}
```

字段说明：

| 字段 | 类型 | 说明 |
| --- | --- | --- |
| `version` | Int | 当前为 1；未知版本按空统计处理并保留原文件 |
| `bookId` | String | 与文件名一致；不一致时以文件名为准并修正 |
| `totalMs` | Long | 该书累计有效阅读毫秒数；加载时用 `days` 重算，若不一致以重算值为准 |
| `days` | Map<String, Long> | `yyyy-MM-dd` → 毫秒；只保存有值的日期 |
| `lastReadAt` | Long | 最近一次有效阅读的墙钟时间，用于排序和回填 |
| `finished` | Boolean | 是否读完 |
| `finishedAt` | Long? | 首次/最近一次标记读完的时间；取消后为 null |
| `finishOverride` | Boolean? | `null`=允许自动；`true`=手动读完；`false`=手动未读完 |

编码要求：

- 使用 `org.json`，与项目现有数据格式一致。
- 写入 `AtomicFile`；先写临时文件，再原子替换。
- 解析失败时尝试 `.bak`；仍失败则隔离坏文件，返回空统计。
- `days` 中非正数、非法日期、超出合理范围（如未来 1 天以上）的条目忽略。
- `totalMs` 不超过 `Long.MAX_VALUE`，累计时使用饱和加法，避免溢出。

### 8.3 聚合快照

`ReadingStatsSnapshot` 由 `ReadingStatsStore` 在内存中聚合：

```kotlin
data class ReadingStatsSnapshot(
    val books: Map<String, BookReadingStats>,
    val totalMs: Long,
    val byDay: Map<LocalDate, Long>,
    val finishedCount: Int,
    val readingDays: Int,
    val averagePerReadingDayMs: Long,
    val currentStreak: Int,
    val lastFinishedBookId: String?,
    val loaded: Boolean,
)
```

`BookReadingStats` 包含 `bookId`、`totalMs`、`days`、`lastReadAt`、`finished`、`finishedAt`、`finishOverride`。UI 侧另有 `hasRecord: Boolean = true`，用于让“取消读完”的零时长记录继续留在列表里。

聚合规则：

- `totalMs = sum(book.totalMs)`。
- `byDay = sum(book.days)`。
- `finishedCount = count(book.finished && book.format != NOTE)`。NOTE 本身不会创建统计文件。
- `readingDays = count(byDay[date] >= 60_000)`。
- `averagePerReadingDayMs = totalMs / readingDays`（整数除法；0 时返回 0，UI 显示“—”）。
- `currentStreak`：从今天开始；如果今天不足 1 分钟，从昨天开始；向前逐日检查 `byDay[date] >= 60_000`，遇到不满足即停止；未来日期忽略。

### 8.4 删除、重导入与同步

- **删除书**：`ReaderController.removeBook` 在 `LibraryRepository.remove` 成功后调用 `ReadingStatsStore.removeBook(bookId)`，删除对应文件并从内存快照移除。累计时长和读完本数相应减少，与现有移除提示“阅读记录会清除”一致。
- **删除无限笔记**：没有统计文件，调用删除为 no-op。
- **重新导入同一文件**：现有 `stableId(uri)` 会得到相同 bookId，但统计文件已在删除时移除，因此重新导入从 0 开始。这是有意的“移除即清除”语义。
- **应用卸载 / 清除数据**：统计文件删除。
- **OneDrive 同步**：不包含统计文件；新设备即使恢复了书库和进度，阅读时长也从该设备开始记录。
- **Android 系统备份 / 设备迁移**：`filesDir` 默认会进入系统备份，统计文件会跟随；不包含任何账号或网络数据。若后续要排除，可在 `backup_rules.xml` 中显式排除 `stats/`。

### 8.5 迁移、清理与损坏文件

启动后、书库加载成功时执行：

1. 枚举 `stats/v1/*.json`，解析到内存。`version` 大于当前支持版本时，不解析、不参与聚合，把文件重命名为 `<bookId>.unsupported-v<version>-<timestamp>.json` 后隔离，允许该书写入新的 v1 文件；这样降级安装不会在下次 flush 时覆盖新版本数据。
2. JSON 损坏：尝试 `.bak`；仍失败则重命名为 `<bookId>.corrupt-<timestamp>.json`，以空统计继续，并显示一次读取失败提示。
3. 删除不属于当前书库的孤儿统计文件（只在书库非空或确实加载成功时执行，避免书库读取失败误删）。
4. 对没有统计文件的非 NOTE 书执行 7.3 的幂等读完回填。
5. 不修改任何书籍 JSON、进度、封面或原文件。

当 `totalMs == 0 && finishedCount > 0` 时，统计页显示一条说明：

> 阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。

## 9. 信息架构与导航

### 9.1 入口

**主入口**：书架顶栏新增一个柱状图图标，位置在“添加”之后、“更多”之前。

- 图标：`Icons.Rounded.BarChart`（material-icons-extended 已引入）。
- 48dp 触控区域，`contentDescription = "阅读统计"`。
- 样式：与“更多”一致的 `IconButton`，`tint = MaterialTheme.colorScheme.primary`。
- 在文件夹内也显示；统计是全局的，不随文件夹变化。

**次入口**：书架“更多”菜单第一项增加“阅读统计”，使用同一图标。避免小屏或新用户找不到。

### 9.2 页面路由

```
书架 (Shelf)
  ├─ 点击统计图标 / 菜单 → 阅读统计 (Stats)
  │     ├─ 返回 → 书架
  │     └─ 点击某本书 → 阅读器 (Ready)
  │           └─ 返回 → 阅读统计 (Stats)
  └─ 点击书 → 阅读器 (Ready) → 返回 → 书架
```

- 从统计页打开的书，返回时回到统计页，保留统计页状态和滚动位置。
- 从统计页打开的书若是 NOTE（实际不会出现在列表），按普通笔记处理。
- 旋转屏幕不丢失当前页面；`MainActivity` 已声明 `configChanges`，状态保留。
- 统计页的筛选、周/月页签、选中日期和 `LazyListState` 要提升到 `TwinLeafApp` / `ReaderController` 的 Stats UI 状态中；不能只放在 `ReadingStatsScreen` 内部的 `remember`，否则进入阅读器再返回会丢失。
- 回到书架后再次进入统计页时，可以重置为默认筛选和“今天选中”；本次 Stats 访问期间必须保留。

### 9.3 返回键

- 统计页：系统返回 / 左上角返回 → 书架。
- 阅读器：系统返回 / 左上角返回 → 来源页（统计或书架）。
- 不允许从统计页直接退出应用。

## 10. UI/UX 设计（方案 A：数据仪表盘）

设计稿：`docs/superpowers/specs/assets/reading-stats-a.html`。以下为可实施规格。

### 10.1 设计原则

1. **时间是主角**：首屏最大字号给累计阅读时长。
2. **先总后分**：总览 → 趋势 → 每本书，三层信息。
3. **像书，不像报表**：延续书架的浅蓝、暖白、圆角卡片；避免企业 BI 的密集网格。
4. **本地真实**：不出现社交对比、虚构百分比；所有数字可解释。
5. **不打扰阅读**：统计页是独立页面，阅读界面不新增常驻元素。

### 10.2 横屏结构（≥ 840dp 宽）

```
┌────────────────────────────────────────────────────────────────────┐
│  ‹   阅读统计                                        2026 年 12 月 │
├────────────────────────────────────────────────────────────────────┤
│ ┌──────────────────────────────────────┐ ┌──────────────────────┐ │
│ │ 累计阅读                              │ │  12 本   已读完       │ │
│ │ 42 小时 18 分          ◯ 7 天        │ │  86 天   阅读天数     │ │
│ │ 本周 3h42m · 日均 29m · 阅读 86 天    │ │  29 分   日均时长     │ │
│ └──────────────────────────────────────┘ └──────────────────────┘ │
│ ┌──────────────────────────────────┐ ┌──────────────────────────┐ │
│ │ 阅读  [本周] [本月]   共 3h42m    │ │ 阅读日历  2026 年 12 月  │ │
│ │  32m                             │ │ 一 二 三 四 五 六 日      │ │
│ │  ▂  ▅  █  ·  ▆  █  ▃            │ │ ░ ▒ ▓ █ ░ ▒ ▓ ...        │ │
│ │  一 二 三 四 五 六 日             │ │ 已读 22 天               │ │
│ └──────────────────────────────────┘ └──────────────────────────┘ │
│ ┌──────────────────────────────────────────────────────────────┐ │
│ │ 每本书阅读时长    [全部] [在读] [读完]        共 26 本        │ │
│ │ [封面] 置身事内   6h12m  读完   [封面] 人类简史 5h48m  82%   │ │
│ │ [封面] 三体       4h26m  读完   [封面] 被讨厌的勇气 3h05m 64% │ │
│ └──────────────────────────────────────────────────────────────┘ │
└────────────────────────────────────────────────────────────────────┘
```

页面整体使用 `LazyColumn`，顶部栏固定；以下区块依次为 item：

1. Hero + 指标列（横屏同一行；竖屏上下堆叠）。
2. 图表行（横屏两列；竖屏上下堆叠）。
3. 每本书列表（横屏两列网格；竖屏单列）。

页面左右内边距：平板 24dp；窄屏 16dp。区块间距 16dp。

### 10.3 顶部栏

- 高度 56dp，背景使用书架同款 `background → surface` 渐变或半透明 `surface`。
- 左侧 48dp 返回按钮，图标 `ArrowBack`，`contentDescription="返回书架"`。
- 标题“阅读统计”，20sp，`FontWeight.SemiBold`，`onSurface`。
- 右侧当前年月 `2026 年 12 月`，12sp，`onSurfaceVariant`，放在胶囊 `surfaceVariant` 中，仅展示，不可点击。
- 顶部栏不显示分享、设置、清空统计等入口。

### 10.4 Hero 卡片

横屏：占左侧约 2/3；竖屏：整行。

尺寸与样式：

- 最小高度 150dp；圆角 20dp；内边距 24dp（竖屏 20dp）。
- 背景渐变：浅色 `#5270B3 → #6C86C7 → #8FA6D8`；深色 `#2E4573 → #3E5A8E → #5674A8`。
- 右上角半透明装饰圆，`Box` + `Canvas`，低对比，不承载信息。
- 文案颜色 `Color.White`。

内容：

| 元素 | 规格 |
| --- | --- |
| 标签“累计阅读” | 12sp，`letterSpacing=0.14em`，白色 80% |
| 总时长 | 44sp（竖屏 38sp），Bold；单位“小时/分”16sp Medium，白色 90% |
| 副行 | 13sp，白色 88%：`本周 3 小时 42 分 · 日均 29 分钟 · 阅读 86 天`；无数据时 `开始阅读后，这里会记录你的时间` |
| 连续天数环 | 88dp 圆环，4dp 轨道，进度 `min(currentStreak / 7f, 1f)`；中心 `7` 22sp Bold + `连续天数` 9sp |

连续天数环的语义：

- `currentStreak=0` 时环为空，中心显示 `0`。
- 环是装饰 + 信息，不点击；`contentDescription="连续阅读 7 天"`。

### 10.5 指标列

横屏：右侧 300dp 列，三张卡片纵向排列，间距 10dp。
竖屏：三张卡片横向等分，间距 8dp；隐藏副文案，只保留数字 + 标签。

每张卡片：

- 背景 `surface`，1dp 边框 `surfaceVariant`，圆角 16dp，内边距 14dp×16dp。
- 左侧数字：24sp Bold，`primary`；单位 11sp Medium，`onSurfaceVariant`。
- 右侧：标签 12sp SemiBold `onSurface`；副文案 11sp `onSurfaceVariant`，最多 1 行省略。

| 指标 | 数字 | 标签 | 副文案规则 |
| --- | --- | --- | --- |
| 已读完 | `finishedCount` | 已读完 | 最近读完的书名，如“最近：置身事内”；无则“还没有读完的书” |
| 阅读天数 | `readingDays` | 阅读天数 | `本周 X 天`（本周有阅读的天数） |
| 日均时长 | 格式化后的 `averagePerReadingDayMs` | 日均时长 | 本周总时长，如“本周 3 小时 42 分”；无则“—” |

注意：不要出现“超过 xx% 的读者”。本地没有读者分布数据。

### 10.6 图表卡片

横屏：左侧约 1.25 份；竖屏：整行。卡片样式同上。

头部：

- 左侧标题“阅读”，15sp SemiBold。
- 中间 `SegmentedButton` / 自绘胶囊：`本周` / `本月`，高度 32dp；选中项背景 `surface`，文字 `primary`，未选中 `onSurfaceVariant`。
- 右侧副文案：所选周期的总时长，如“共 3 小时 42 分”；选中某一天后变为“周三 · 48 分钟”。

柱状图：

- 高度 120dp；底部基线 1dp `surfaceVariant`。
- 本周：7 根柱，柱宽 24dp，间距 12dp；顶部数值 10sp `onSurfaceVariant`；底部星期标签 11sp。
- 本月：28–31 根柱，柱宽按可用宽度计算（最小 6dp，最大 14dp），间距 3–6dp；只显示 1、5、10、15、20、25、月末标签，避免拥挤。
- 柱体：`primary` 渐变（顶部略亮）；今日柱 `gold #C59A4A`；选中柱加 2dp `primary` 外框或顶部圆点。
- 高度映射：以所选周期内最大一天为 100%；`height = dayMs / maxDayMs`；非零日最低 4% 高度，零日为 0。数值标签始终显示真实分钟，不能只靠柱高判断。
- 无数据：柱高为 0，显示基线 + 居中提示“这段时间还没有阅读”；不要画假柱。
- 动画：切换周/月时柱高 250ms ease-out；选中 150ms；系统动画关闭时立即完成。
- 点击柱子：选中该日，副文案显示“周三 · 48 分钟”；再次点击同一天不取消。默认选中今天（本周）或今天（本月）。
- 无障碍：本周每根柱 `contentDescription="周三，阅读 48 分钟"`；本月图表只给整体摘要，避免 31 个焦点。

### 10.7 月历热力图

横屏：右侧约 1 份；竖屏：整行。

头部：

- 标题“阅读日历”，15sp SemiBold。
- 月份标签：`2026 年 12 月`，12sp `onSurfaceVariant`；v1 不提供月份切换。
- 右侧“已读 22 天”，11sp `onSurfaceVariant`。

网格：

- 7 列，周一至周日；表头 10sp `onSurfaceVariant`。
- 每格高度 18–22dp（随宽度），圆角 5dp，间距 4dp；整个网格不滚动。
- 0 分钟：`surfaceVariant`（浅色）/ `surfaceVariant`（深色）；未来日期：透明 + 1dp 虚线边框或留空，不可点击。
- 4 档颜色（浅色）：12% / 30% / 55% / 80% 的 `primary`，叠在 `surface` 上；深色使用 `#AEC4FA` 的不同透明度，确保与背景有对比。
- 分档规则：以当前月单日最大值为 100%；`0` 为 0 档；`(0, 25%]` 为 1 档；`(25%, 50%]` 为 2 档；`(50%, 75%]` 为 3 档；`>75%` 为 4 档。最大值为 0 时全部 0 档。这样同一月内深浅能反映相对阅读量；真实分钟数通过点击/读屏获得。
- 图例：`少 ▢ ▢ ▢ ▢ 多`，9sp，右对齐。
- 点击某天：选中格加 2dp `primary` 外框；头部右侧变为“12月5日 · 1小时12分”；不弹窗。
- 无障碍：每格 `contentDescription="12月5日，阅读1小时12分"`；未来/无数据 `"12月8日，无阅读"`。

### 10.8 每本书列表

容器：`surface` 卡片，圆角 18dp，内边距 16dp；标题行 + 列表。

标题行：

- 标题“每本书阅读时长”，15sp SemiBold。
- 副标题“按累计时长排序”，11sp `onSurfaceVariant`。
- 右侧筛选 chips：`全部` / `在读` / `读完`；选中 `primary` 背景白字，未选中 `surface` + 1dp 边框。
- 计数“共 26 本”，11sp。

行（横屏两列，竖屏单列）：

- 高度 ≥ 72dp；封面 40×56dp，圆角 6dp，使用现有着色/封面加载逻辑；无封面时使用书名占位。
- 标题 14sp SemiBold，最多 2 行，`TextOverflow.Ellipsis`。
- 元信息行：
  - 未读完：3dp 进度条 + 百分比 10.5sp；
  - 已读完：金色“读完”徽章（浅色 `#FBF4E5` 背景、`#8A6A25` 文字、`#EAD7AE` 边框；深色对应深金）。
- 右侧时间：13sp SemiBold `primary`，如“6 小时 12 分”；0 时长但已读完显示“—”。
- 最右侧 32dp `MoreVert` 图标，`contentDescription="管理《书名》"`；点击打开菜单：
  - 打开书籍
  - 标记为读完 / 取消读完
- 整行点击：打开书籍（与书架一致）。
- 长按：与 MoreVert 相同菜单（可选，作为快捷方式）。

列表规则：

- 只展示 `hasRecord=true`（存在统计文件）或 `finished=true` 的非 NOTE 书。
- “全部”按 `totalMs` 降序；时长相同时按 `finished` 降序、`lastReadAt` 降序、书名自然排序。
- “在读” = 未读完且 `hasRecord=true`；“读完” = `finished=true`。
- 迁移产生的零时长“读完”书在用户点“取消读完”后仍保留在列表（因为统计文件还在），显示为“在读”+“—”，用户可再次标记；不会因为取消而突然消失。
- 筛选无结果时，卡片内显示“没有符合条件的书”。
- 空列表（无任何可展示书）：显示“翻开一本书，阅读时长会记录在这里”+ 按钮“去书架挑一本”（返回书架）。
- 列表与页面共用一个 `LazyColumn`，横屏两列通过 `chunked(2)` 的行实现，避免嵌套滚动。

### 10.9 空状态、加载、错误

**加载**

- 首次进入且 `ReadingStatsStore` 尚未加载完成：显示骨架屏。
- 骨架：Hero 大矩形 + 三块小矩形 + 两个图表矩形，使用 `surfaceVariant`，1.2s 透明度脉冲；系统动画关闭时静态显示。
- 加载通常 < 300ms；超过 2s 显示“正在读取阅读统计…”文本。

**完全无数据**

- Hero：`0 分钟`，副行“开始阅读后，这里会记录你的时间”，环 `0`。
- 指标：0 本 / 0 天 / —。
- 图表：空状态文案“本周还没有阅读” / “这个月还没有阅读”。
- 书列表：空状态 + “去书架挑一本”按钮。
- 不显示错误、红色或责备性文案。

**有读完但无时长（迁移用户）**

- 正常显示已读完数量；Hero 显示 `0 分钟`。
- 在页面底部显示信息条：“阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。”
- 用户产生任意阅读时长后隐藏。

**读取失败**

- 页面顶部显示非阻塞信息条：“部分统计记录读取失败，已重新开始记录。” + “重试”。
- 仍展示能读取到的数据。
- 写入失败：“部分阅读时长尚未保存” + “重试”；不阻塞阅读。

### 10.10 竖屏 / 窄屏布局

```
┌──────────────────────────────┐
│ ‹  阅读统计          12 月   │
├──────────────────────────────┤
│ ┌──────────────────────────┐ │
│ │ 累计阅读                  │ │
│ │ 42 小时 18 分       ◯ 7  │ │
│ │ 本周 3h42m · 日均 29m     │ │
│ └──────────────────────────┘ │
│ ┌──────┐ ┌──────┐ ┌──────┐  │
│ │12 本 │ │86 天 │ │29 分 │  │
│ │已读完│ │阅读天│ │日均  │  │
│ └──────┘ └──────┘ └──────┘  │
│ ┌──────────────────────────┐ │
│ │ 阅读 [本周][本月]         │ │
│ │ 柱状图                    │ │
│ └──────────────────────────┘ │
│ ┌──────────────────────────┐ │
│ │ 阅读日历  ‹ 12月 ›        │ │
│ │ 热力图                    │ │
│ └──────────────────────────┘ │
│ ┌──────────────────────────┐ │
│ │ 每本书 ...                │ │
│ │ [单列行]                  │ │
│ └──────────────────────────┘ │
└──────────────────────────────┘
```

- 断点：`>= 840dp` 用横屏双列；`< 840dp` 用单列。
- 竖屏时指标卡片隐藏副文案；数字和标签保持一行。
- 图表高度从 120dp 降到 104dp；月柱更细。
- 月历单元格高度 18dp；如果字号放大导致拥挤，月份标签换行到标题下方。
- 大字号（系统字体 1.3x+）：Hero 时间允许换行，指标卡改为纵向排列，图表高度可增至 140dp。

### 10.11 深色模式

- 全部颜色取 `MaterialTheme.colorScheme`；Hero 使用深色渐变。
- 柱状图：普通柱 `#AEC4FA`，今日柱 `#D8B36A`，轨道 `#2D3B50`。
- 热力图：0 档 `#202A3A`，1–4 档使用 `#AEC4FA` 的 12% / 28% / 52% / 78% 叠在 `surface` 上。
- 读完徽章：背景 `#3A3222`，文字 `#E3C98F`，边框 `#5A4A2E`。
- 不使用纯黑；Hero 文字保持白色。
- 主题切换（系统 → 浅色 → 深色）立即生效，不重置页面状态。

### 10.12 动效

- 柱状图首次出现 / 切换周月：柱高 250ms `FastOutSlowInEasing`。
- 选中柱 / 热力格：外框和颜色 150ms。
- 页面进入：可选 180ms 淡入 + 4dp 上移；不做复杂共享元素。
- 所有动画遵循系统“动画时长缩放”；为 0 时立即完成。
- 不做循环闪烁、彩带、数字滚动动画。

### 10.13 无障碍

- 所有图标按钮 ≥ 48dp 触控区，提供 `contentDescription`。
- 图表提供整体摘要：`"本周阅读 3 小时 42 分，最高为周六 1 小时 3 分"`。
- 周柱状图每根柱可聚焦，读屏文案包含星期和分钟；月柱图整体摘要 + 月历逐格可读。
- 读完状态不能只靠颜色：同时显示“读完”文字徽章。
- 文字对比度：Hero 白字对渐变 ≥ 4.5:1；金色徽章文字对浅金背景 ≥ 4.5:1。
- 支持系统字体缩放；1.3x 以上切换单列/纵向指标。
- 支持 RTL 布局方向；返回箭头随布局方向镜像，星期顺序仍按周一开始。
- 触控目标不重叠；书行和 MoreVert 之间保留 8dp 间隔。

### 10.14 文案表

| 位置 | 中文文案 |
| --- | --- |
| 页面标题 | 阅读统计 |
| 书架入口 | 阅读统计 |
| Hero 标签 | 累计阅读 |
| Hero 空状态副行 | 开始阅读后，这里会记录你的时间 |
| 连续天数 | 连续天数 |
| 指标 1 | 已读完 |
| 指标 1 最近读完 | 最近：{书名} |
| 指标 1 空 | 还没有读完的书 |
| 指标 2 | 阅读天数 |
| 指标 2 副文案 | 本周 {n} 天 |
| 指标 3 | 日均时长 |
| 指标 3 副文案 | 本周 {时长} |
| 图表标题 | 阅读 |
| 周期 | 本周 / 本月 |
| 图表合计 | 共 {时长} |
| 图表选中日 | {周三} · {48 分钟} |
| 图表空 | 这段时间还没有阅读 |
| 日历标题 | 阅读日历 |
| 日历已读 | 已读 {n} 天 |
| 日历空 | 这个月还没有阅读 |
| 书列表标题 | 每本书阅读时长 |
| 书列表副标题 | 按累计时长排序 |
| 筛选 | 全部 / 在读 / 读完 |
| 计数 | 共 {n} 本 |
| 读完徽章 | 读完 |
| 书列表空 | 翻开一本书，阅读时长会记录在这里 |
| 书列表空按钮 | 去书架挑一本 |
| 筛选空 | 没有符合条件的书 |
| 标记读完 | 标记为读完 |
| 取消读完 | 取消读完 |
| 迁移提示 | 阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。 |
| 读取失败 | 部分统计记录读取失败，已重新开始记录。 |
| 写入失败 | 部分阅读时长尚未保存 |
| 重试 | 重试 |
| 返回 | 返回书架 |
| 时间格式 | {n} 小时 {m} 分 / {n} 分钟 / 不到 1 分钟 / — |

### 10.15 设计 Token

| Token | 浅色 | 深色 |
| --- | --- | --- |
| 页面背景 | `#F1F5FC` → `surface` 渐变 | `#141B27` → `surface` 渐变 |
| 卡片背景 | `#FAFCFF` | `#202A3A` |
| 卡片边框 | `#E4EBF8` | `#2D3B50` |
| 主色 | `#5D78B9` | `#AEC4FA` |
| 主色深 | `#48629E` | `#8FA9E8` |
| 正文 | `#243451` | `#E0E7F5` |
| 次要文字 | `#52617B` | `#AFBBD0` |
| 今日柱 | `#C59A4A` | `#D8B36A` |
| 柱轨道 | `#E4EBF8` | `#2D3B50` |
| 读完徽章背景 | `#FBF4E5` | `#3A3222` |
| 读完徽章文字 | `#8A6A25` | `#E3C98F` |
| Hero 渐变 | `#5270B3 → #6C86C7 → #8FA6D8` | `#2E4573 → #3E5A8E → #5674A8` |
| 圆角 Hero | 20dp | 20dp |
| 圆角卡片 | 16dp | 16dp |
| 页面内边距（平板/窄屏） | 24dp / 16dp | 同左 |
| 区块间距 | 16dp | 16dp |
| Hero 时间字号 | 44sp / 38sp（窄屏） | 同左 |

字体刻度：

- Hero 44sp Bold
- 指标数字 24sp Bold
- 页面标题 20sp SemiBold
- 区块标题 15sp SemiBold
- 正文 13sp
- 次要 11sp
- 图表标签 10–11sp

## 11. 交互细节

| 交互 | 行为 |
| --- | --- |
| 点击书架统计图标 | 打开统计页；若统计尚未加载，显示骨架屏 |
| 点击“更多 → 阅读统计” | 同上 |
| 点击返回 / 系统返回 | 统计页 → 书架 |
| 点击周/月切换 | 图表切换当前周 / 当前月；默认选中今天 |
| 点击柱子 | 选中该日，图表副文案显示日期 + 时长；不弹窗 |
| 点击月历格 | 选中该日，日历头部显示日期 + 时长；不弹窗 |
| 点击筛选 chip | 过滤书列表；无结果时显示“没有符合条件的书” |
| 点击书行 | 打开该书；返回时回到统计页 |
| 点击书行 MoreVert | 菜单：打开书籍 / 标记为读完 / 取消读完 |
| 长按书行 | 同 MoreVert 菜单（可选） |
| 标记为读完 | 立即更新徽章、读完数、最近读完书名；不弹确认框 |
| 取消读完 | 立即更新；若进度仍 100%，本次会话不再自动标记 |
| 旋转屏幕 | 保持页面、筛选、选中日期、滚动位置 |
| 页面跨过本地午夜 | 自动刷新“今天”、周/月图表、连续天数和月份标签；不需要每秒刷新 |
| App 从后台回到统计页 | `ON_RESUME` 时刷新快照 |
| 打开阅读器再返回 | 统计页刷新总时长和该书时长；保持筛选和滚动位置 |
| 从统计页打开书 | 阅读器返回后回到统计页，而不是书架 |

## 12. 测试与验收

### 12.1 JVM 单元测试

新增 `app/src/test/java/com/localreader/twinleaf/stats/`：

1. `ReadingTimeTrackerTest`
   - 正常累计 3 分钟 → 当天桶 +180000ms。
   - 空闲 5 分钟后不再累计；交互后从当前时刻重新计时，不补空闲段。
   - 暂停/恢复不重复计时。
   - 跨午夜拆成两个日期桶。
   - 系统墙钟回拨时总时长不减少。
   - 单次 tick 超过 IDLE 时被截断。
2. `ReadingStatsCodecTest`
   - JSON 往返一致。
   - `totalMs` 与 `days` 不一致时以重算值为准。
   - 损坏 JSON → 返回空统计，不抛异常。
   - 非法日期/负数毫秒被忽略。
   - 未知 `version` → 隔离为 `.unsupported-vN-*`，不参与聚合。
3. `ReadingStatsAggregatorTest`
   - 总时长 = 所有书之和。
   - 阅读天数只统计 ≥ 1 分钟。
   - 日均 = 总时长 / 阅读天数；0 天时显示 `—`。
   - 连续天数：今天有阅读、今天无阅读但从昨天连续、断档。
   - 周从周一开始；月边界正确。
4. `FinishedBookTest`
   - 进度 99.9% + 60 秒 → 自动读完。
   - 进度 99.9% + 59 秒 → 不自动读完。
   - 手动取消后，即使进度 100% 也不再自动标记。
   - 手动标记优先。
   - 迁移回填只处理 progress ≥ 99.9% 的非 NOTE 书。
5. `ReadingStatsStoreTest`
   - 写入/读取单本文件。
   - 删除书删除文件并更新聚合。
   - 孤儿文件清理。
   - 写入失败保留脏数据并重试（可注入文件系统）。
   - NOTE 不创建统计。
   - store 未 ready 时 flush 延迟，ready 后合并，不覆盖旧数据。
   - 零时长“读完”书取消读完仍保留 `hasRecord`。
6. `ReadingChartMathTest`
   - 柱高相对最大值；零日为 0；非零日最低 4%。
   - 热力图 25/50/75% 分档；整月为 0 时全 0 档。
   - 未来日期不参与分档和点击。

### 12.2 Compose / Android 测试

1. 书架顶栏显示统计图标，点击进入统计页。
2. 空状态显示“翻开一本书，阅读时长会记录在这里”。
3. 有数据时 Hero、指标、图表、书列表正确显示。
4. 周/月切换改变柱子数量（7 → 28–31）。
5. 点击书行 MoreVert → 标记读完 → 徽章和已读完数 +1。
6. 返回键从统计页回书架；从统计页打开书再返回回统计页。
7. 深色模式下文字和图表可见。
8. 竖屏布局单列，指标卡一行三张。
9. 系统字体 1.3x 不截断 Hero 时间和指标标签。
10. 旋转屏幕保持筛选和滚动位置。

### 12.3 真机验收

至少一台 Android 平板（优先 OPPO Pad 4 Pro）和一台模拟器：

1. 打开 PDF 读 3 分钟 → 返回统计页显示约 3 分钟。
2. 打开 EPUB 读 2 分钟 → 该书时长增加。
3. 阅读中按 Home 键 2 分钟 → 不计入；返回后继续计时。
4. 阅读中锁屏 2 分钟 → 不计入。
5. 停留在一页 6 分钟不操作 → 最多计 5 分钟；触摸后重新计时。
6. 读到最后一页且已读 ≥ 60 秒 → 已读完 +1。
7. 跳页到最后一页且不足 60 秒 → 不自动读完；手动标记可 +1。
8. 删除一本书 → 该书从列表消失，总时长和读完数减少。
9. 打开无限笔记 10 分钟 → 统计不增加。
10. 深色/浅色切换、横竖屏切换 → 页面正常。
11. 阅读时翻页、书写、滚动无可感知卡顿；统计写入不影响帧率。
12. 统计页加载 < 300ms（典型书库）；月柱图无掉帧。
13. 统计文件损坏（手动改坏）→ 应用不崩溃，显示重新开始提示。

### 12.4 性能指标

- 阅读器翻页 P95 帧时间不因统计功能增加 > 1ms。
- 统计页首屏 < 300ms（100 本书、1 年数据）。
- 单次统计写入 < 20ms（IO 线程）。
- 统计页内存增量 < 5MB（典型书库）。
- 无网络请求。

## 13. 发布

- `versionName = "3.1.0"`，`versionCode = 34`。
- README 增加 3.1.0 更新段落，说明：
  - 新增阅读统计：总时长、读完本数、阅读天数、日均、连续天数、周/月柱状图、月历、每本书时长。
  - 阅读时长从 3.1.0 开始记录；已读完按原有进度回填。
  - 统计仅保存在本机，不参与 OneDrive 同步；删除书会清除该书统计。
- 新增 `verification/VERIFICATION-3.1.0.md` 记录测试结果。
- 不修改书籍、进度、批注、笔记、同步协议的数据格式。

## 14. 已定决策与留给实现者

### 14.1 本设计已定（评审时请重点看）

1. 统计只覆盖 PDF / EPUB；无限笔记和 PDF 手写笔迹不单独计时/计数。
2. 删除书会删除该书统计，累计时长和读完数随之减少。
3. 旧版本只回填“已读完”，不回填时长。
4. 空闲阈值 5 分钟；每 15 秒结算、每 30 秒落盘。
5. 自动读完阈值：进度 ≥ 99.9% 且该书累计 ≥ 60 秒；手动覆盖优先。
6. 日均 = 总时长 ÷ 有阅读的天数（≥1 分钟）。
7. 连续天数：今天没读时从昨天起算，不立即清零。
8. 周从周一开始；v1 只展示当前周、当前月，不做历史月份浏览。
9. 统计页从书架右上角图标进入；从统计页打开书，返回回统计页。
10. 不接入 OneDrive 同步；不包含社交对比。

### 14.2 实现层面的默认决策（评审时可推翻）

这些是构建者检查后补齐的默认值，不需要用户逐条确认：

1. 统计 store 未加载完时，计时先在内存累计，flush 延迟；ready 后合并，绝不用空记录覆盖旧文件。
2. 读完回填是每次启动执行的幂等 pass，不是一次性迁移；只处理没有统计文件的书。
3. 柱高相对所选周期最大值；热力图分档相对当前月最大值（25% / 50% / 75% 分界），并保留真实分钟标签/读屏信息。
4. 有统计文件的零时长书在“取消读完”后仍留在列表，显示“—”，可再次标记。
5. 统计页跨过本地午夜、或从后台回到前台时刷新快照；不要求每秒刷新。
6. 未知版本的统计文件在写入前隔离为 `.unsupported-vN-*`，避免降级覆盖新版本数据。

### 14.3 留给实现者

- Compose 文件拆分、状态提升方式、`LazyColumn` 的具体组织。
- 柱状图用 Canvas 还是 Row 实现；只要满足高度、颜色、点击和无障碍要求即可。
- 骨架屏的具体形状和动画细节。
- 统计文件的原子写入封装方式；可复用现有 `AtomicFile` 模式。
- 测试替身（时钟、文件目录）的具体注入方式。
- 文案的细微润色；不得改变统计口径和页面结构。

## 15. 附录

### 15.1 设计稿

- 可交互 HTML：`docs/superpowers/specs/assets/reading-stats-a.html`
- 静态预览：`docs/superpowers/specs/assets/reading-stats-a.png`（由 HTML 生成）

### 15.2 数据示例

```json
{
  "version": 1,
  "bookId": "9f2c8d1a7b3e4f5c6d7e8f9a0b1c2d3e4f5a6b7c8d9e0f1a2b3c4d5e6f7a8b9c",
  "totalMs": 22320000,
  "days": {
    "2026-12-01": 1920000,
    "2026-12-02": 2400000,
    "2026-12-05": 3600000,
    "2026-12-06": 4680000
  },
  "lastReadAt": 1799999999999,
  "finished": true,
  "finishedAt": 1799999999999,
  "finishOverride": null
}
```

### 15.3 相关文件索引

| 内容 | 路径 |
| --- | --- |
| 统计状态机 | `app/src/main/java/com/localreader/twinleaf/stats/ReadingTimeTracker.kt` |
| 统计存储 | `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsStore.kt` |
| 统计模型/编解码 | `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsModels.kt` |
| 统计页 | `app/src/main/java/com/localreader/twinleaf/ui/ReadingStatsScreen.kt` |
| 柱状图 | `app/src/main/java/com/localreader/twinleaf/ui/components/ReadingBarChart.kt` |
| 月历热力图 | `app/src/main/java/com/localreader/twinleaf/ui/components/ReadingHeatmap.kt` |
| 单元测试 | `app/src/test/java/com/localreader/twinleaf/stats/` |

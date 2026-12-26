# 更新日志

本项目的版本记录。**每次发版都要在这里加一节**，Release 说明会自动摘取对应段落
（见 `.github/workflows/build-apk.yml` 的「提取本版更新说明」步骤）。

格式约定：

```markdown
## v5.x

### 新增
- …

### 修复
- …

### 变更
- …
```

---

## v5.16

### 修复（队列位置不显示）
- 自研面板替换旧 WebUI 后，把 dashboard 里的
  inQueue / queuePosition / queueOnlinePlayers / queuePos 写死成了 0/空，
  App 状态页的「队列位置」就一直是“未在排队”。
- 现在补回旧 WebUI 的 QueueParser 逻辑：
  - 监听 ClientboundSetSubtitleTextPacket，解析形如 "510 在线 | 位置: 154" 的字幕；
  - ClientboundClearTitlesPacket 收到时清空位置；
  - 断线 / 队列完成事件时重置；
  - 2b2t 仍走 ZenithProxy 原生 Proxy.isInQueue() / getQueuePosition()。
- 调试端点：POST /api/queue/state、POST /api/queue/test {"text":"510 在线 | 位置: 154"}。
- 实测：真实字幕解析出 position=154 / online=510，dashboard 正确返回。

### 新增：自动喝不祥之瓶（Ominous Bottle）
- 袭击助手页里新增「自动喝不祥之瓶」：**按间隔自动喝瓶触发/续上袭击**，让袭击助手有活可干。
- 默认认两种物品 id：
  - 原版 ominous_bottle（1384）
  - **mc.example.com 实际用的 honey_bottle（1277）+ 自定义组件** —— 物品提示里能看到
    minecraft:honey_bottle 那行，所以不能只认原版 id。
- 喝法：**主手临时切槽 → click right useItem mainHand → 喝完切回原槽**。
  不占副手（副手留给图腾保命）。
- App 上可设间隔秒数（最小 10）、立即喝一瓶、看已喝次数与快捷栏剩余瓶数。

### 踩坑记录（重要）
- 直接发 ServerboundUseItemPacket 服务端**不认**（物品不消耗）。
- 通过 InputManager 持续提交 rightClick 也**不生效**。
- **真正有效的是 ZenithProxy 自带的 click 命令**：
  click right useItem mainHand → 回显 Using Item | Hand: main_hand | Item: honey_bottle，
  且物品数量确实 -1。所以最终实现走命令，而不是自发包。
- 快捷栏槽位换算：物品列表是绝对槽位（36..44），而 SetCarriedItem 要的是 0..8，
  必须 slot - 36；早期版本直接混用导致“一直在切槽”，已修。

### 实测
`
喝前: 38 -> honey_bottle "" (x23) [Held]
执行: /api/drink/now
回显: 已喝（快捷栏第 3 格） count=1
喝后: 38 -> honey_bottle "" (x22) [Held]
`

---
## v5.15

### 新增
- **袭击助手（Raid Assistant）**，移植自 SW-meteor-addon 的 SWRaidAssist671。
  原插件的行为是「袭击期间按随机间隔喝药 + 开/关背包」，属于客户端界面动作；
  机器人没有背包界面，因此在 bot 上等价的实现是：

  | 原插件 | bot 版（等价物） |
  | --- | --- |
  | 自动喝药 | 开 **autoEat**（自动进食） |
  | 开/关背包保持活跃 | 开 **antiAfk**（防挂机） |
  | —（原插件不战斗） | **自动把 killAura 目标切成袭击怪并开启** |

- 袭击判定：读 Boss 栏，标题包含 Raid / 袭击 即视为袭击进行中。
- 进入袭击：自动 killAura targetCustom add 七种袭击怪
  （pillager / vindicator / evoker / ravager / vex / witch / illusioner）+ 开 killAura + autoEat + antiAfk。
- 袭击结束：**逐项还原**——删掉本次加的目标、恢复 killAura/targetCustom/autoEat/antiAfk 的原状态。
- App「功能」页新增绿色入口条「袭击助手」，点进去是独立页：
  开关、三个子选项、保存、立即检测、**模拟袭击 / 结束模拟**（不用真等一场袭击就能验证链路）。

### 新增接口（面板插件）
- POST /api/raid/get 读状态
- POST /api/raid/set {enabled, autoFight, autoEat, antiAfk, pollSeconds}
- POST /api/raid/check 立即检测
- POST /api/raid/simulate / eset 模拟开始 / 结束并还原（调试用）

### 实测
- 模拟袭击后目标列表：[ZOMBIFIED_PIGLIN, PILLAGER, VINDICATOR, EVOKER, RAVAGER, VEX, WITCH, ILLUSIONER]，
  AutoEat: on、AntiAFK: on。
- 结束模拟后目标恢复成 [ZOMBIFIED_PIGLIN]，模块状态一并还原。

---
## v5.14

### 重大变更：面板不再依赖 wxh1024 的 ZenithProxy-WebUI
- **自己写了一个 ZenithProxy 插件** plugin/（id: botctl），一个 jar 提供 App 需要的全部接口：
  认证（Cookie + 账号密码双通道）、/api/dashboard、/api/commands、/api/logs/stream（SSE）、
  /api/whitelist、地图静态文件与删除、定时喊话、/api/health。
- **地图/喊话从 8081 移到面板端口**，8081 那个 Python 服务已停用（systemctl disable --now mapadmin）。
  现在整台机器只为 App 开一个 HTTP 端口。
- App 5.14：地图与喊话改走面板端口，不再写死 8081。

### 修复（同日）
- **日志页出现彩色乱码** [38;5;161m：终端日志带 ANSI 转义，插件原样推给了 App。
  现在 appender 里统一剥离 ANSI（含 ESC 被吞后的残缺形式 [38;5;161m）。
- **日志页不如以前简洁**：一是同一条视野事件被 Module 和 Terminal 各推一次，
  二是 DEBUG 层大量 security / X509Certificate 噪音。
  现在 **只推 INFO 及以上**、**跳过 Terminal 回显**（命令结果仍走 /api/commands 的结构化输出），
  并过滤掉 15 个底层噪音 logger。实测 8 秒内从 500+ 条降到 28 条。
### 实现要点（踩过的坑，写下来防回归）
- 日志：插件把自己挂成 **logback appender**（UnsynchronizedAppenderBase），环形缓冲 + 每客户端一条队列。
- 命令：Globals.COMMAND.execute(ctx)；**输出要从 ctx.getEmbed() 渲染**
  （
ame: value 拼回来就是终端文本），不能指望 CommandSource——很多命令不经过它。
- 不能靠"等日志安静"来判定命令结束：这个服聊天很活跃，Terminal 日志一刻不停，
  曾把面板线程池活活卡死。现在改成固定 700ms 采集窗口 + 全局命令串行锁。
- 地图静态文件做了目录穿越防护（/maps/../config.json 返回 401/404）。

### 部署脚本
- server/deploy_zenith.sh 重写：改为**自动编译并安装** BotCtl 插件（javac + jar，无需联网），
  不再下载/安装 WebUI，也不再装 8081 服务；会把残留的 WebUI jar 移进 backup 防抢端口。
- scripts/fetch-upstream.sh 只下载 ZenithProxy.jar 一个依赖。

### 依赖变化
- 运行时依赖从「ZenithProxy + ZenithProxy-WebUI」减为 **只有 ZenithProxy**。
  WebUI 仅作为历史参考保留在 NOTICE 中，不再分发也不再使用。

---
## v5.13

### 变更
- **生物白名单改成折叠入口**：不再把 75 个复选框直接铺在「功能」页里。
  现在「自动攻击」行下面是一条**灰色圆角条**「killAura 生物白名单 ›」，
  右边显示当前勾选数量；点它进入**独立整页**，左上角「← 返回」或系统返回键收起。
  入口位置：自动攻击 → 入口条 → 刷新全部模块状态 → 反作弊警告。
- 白名单整页内含：状态条（已勾选 / KillAura / 自定义目标 / 列表外已启用）、
  手动添加输入框、刷新按钮、分组复选框列表。

### 说明
- 状态同步仍然只认服务器 killAura 命令的回显，不在 App 里缓存猜测。

---
## v5.12

### 新增
- **KillAura 生物白名单**（「功能」页，紧挨自动化模块）：内置 **75 种生物**的勾选列表，
  按「下界 / 主世界敌对 / 中立 / 被动 / 末地 / Boss」分组，勾选即加入攻击目标，取消即移除。
  - 勾选执行 killAura targetCustom add <id>，并自动打开 killAura targetCustom on
  - 取消执行 killAura targetCustom del <id>
  - 顶部实时显示「已勾选 N 种 / KillAura 开关 / 自定义目标开关」，以及服务器上
    已启用但不在列表里的目标（列表外已启用）
  - 支持手动输入任意生物 id（自动转小写、自动去掉 minecraft: 前缀）
  - 有「刷新」按钮，直接从 killAura 命令回显同步状态

### 说明
- 实体 id 必须**小写**：laze ✅ / minecraft:blaze ✅ / BLAZE ❌（Invalid registry key）
- 一个都不勾时 KillAura 不会攻击任何生物（会显示红色提示）

### 测试
- 目标列表解析单测 4 项（单个/多个/空列表/真实长回显）全部通过。

---
## v5.11

### 修复
- **坐标解析不认识科学计数法**：Module 日志里的坐标是 1.3111833266436212E7 这种写法，
  旧正则只匹配 [0-9.]，于是 Z 值被读成 1.16 → 四舍五入成 **1**，
  通知里出现 坐标(1210372 70 1) 这种垃圾。现已支持 E 指数。
- **取整改成向下取整**：同一条事件，Terminal 日志给整数 1210371，
  Module 日志给 1210371.9。旧代码四舍五入成 1210372，两边差 1 就被判定成
  "坐标变了"。现在统一 loor，两边对齐，重复事件自动合并。
- **Player Left Visual Range 被误判为"进入"**：多行块只排除了 Logout，
  离开视野的块也被当成进入事件 → 每次离开都推一条通知。现在按
  Left Visual Range 正确分类为"离开"。
- **去掉了"离开后回来补一条"**：实测该服玩家在视野边缘每 2 秒 enter/leave 一次
  而坐标完全不变，这条规则会造成持续轰炸。现在**只认坐标变化**。

### 测试
- 新增 pp/tools/NearbyGateTest.java：用**真实服务器日志原文**做回归——
  双 logger（Module + Terminal）、科学计数法、反复进出视野。
  整段 19 条日志序列期望只产生 **3** 次通知，实测通过。
  不需要 Android/真机，javac + java 即可跑（跑法写在文件头注释里）。

---
## v5.10

### 修复
- **通知反复弹的真正原因**：旧逻辑用「机器人与该玩家的距离」判断有没有变化，
  机器人一移动距离就变，于是**站着不动的玩家也会被反复提醒**。
  现在改成**只比较被检测玩家自己的坐标**，与机器人位置完全无关。
- **日志没带坐标时每条都提醒**：以前没有坐标可比时会被当成"变了"，
  于是每条 enter 事件都弹。现在无坐标只提醒一次，除非他离开过又回来。
- **日志流重连重放历史**导致补发旧通知：现在只处理 2 分钟内（服务器与手机
  时钟允许有偏差）的日志条目，历史回放直接丢弃。

### 变更
- **通知正文去掉距离**，只显示玩家坐标：坐标(123 67 321)。
  坐标直接取自附近玩家日志里那一条的 Coordinates 字段。
- 玩家**离开视野 / 下线本身不再通知**（那不算坐标变动），只把它记为"离开过"，
  这样他回来时会补一条提醒。
- 不再为了算距离去反复调用 status 命令，通知链路开销更小。

### 测试
- NotifyGate 单测扩到 **19 项**：原地不动、X/Y/Z 任意方向变动、离开后回原位、
  无坐标事件、多玩家互不干扰，全部通过。

---
## v5.9

### 修复
- **通知里的距离算错了**：之前从 `dashboard` 读机器人坐标，但该接口**根本没有坐标字段**
  （只有 `connected` / `health` / `food`），读不到就退回了 `[0, 0, 0]`，于是距离是从
  世界原点算出来的，数字完全没意义。现改为读 `status` 命令的
  `Coordinates: ||[x, y, z]||`，并缓存 20 秒避免频繁发命令。
- **坐标读不到时不再瞎报**：拿不到机器人坐标就显示 `距离: ? 格`，而不是给个错的数字。

### 新增
- **通知去重**：同一个玩家只在「首次进入视野」时提醒；之后只有当他相对于上次提醒
  位置移动**超过 10 格**才会再提醒一次。之前 ZenithProxy 反复推送 enter 事件，
  玩家站着不动也会一直弹通知。
- `NotifyGate` 独立类 + 18 项纯 Java 单测（10 格边界、三维位移、多玩家互不干扰、
  下线后重新进入等）。

### 变更
- **应用图标换成用户提供的草图**（圆角、白底、满幅），5 个密度全套；
  通知栏小图标仍是白色 `>_` 剪影（系统会对小图标再着色，放照片会糊）。
- 构建脚本支持资源编译：`aapt2 compile --dir res` → `aapt2 link --java` → 生成 `R.java`。
- 常驻通知文字会显示「已提醒 N 次」。

---

## v5.8

### 新增
- **附近玩家系统通知**：「日志」页分类按钮下新增开关，有玩家进入视野就推送系统通知。
  通知标题是玩家名，正文是「距离: N 格   坐标(x y z)」。
- 前台服务 `MonitorService` 保持日志流，切后台/锁屏也能收到。
- `Nearby` 类：把 ZenithProxy 多行碎片（Player Name / UUID / Coordinates）拼成结构化事件，
  日志页与通知服务共用一套解析。
- 通知渠道：`nearby`（高优先级，带振动）、`watch`（常驻低打扰）。
- 应用图标资源管线（此前 APK 完全没有图标，只有系统默认）。

### 变更
- 用户名/坐标显示与日志解析重构到 `Nearby`，旧的内联状态机删除。

---

## v5.7

### 新增
- 喊话支持**末尾随机字母**：每条发出时补一个 `a`–`z`，让内容各不相同，
  避免被服务器拦「重复消息」。**不与上一条用同一个字母**（撞了就重抽）。
- 「喊话」页新增勾选框控制该功能（默认开）。

---

## v5.6

### 新增
- **定时喊话**：服务器端定时器（复用 8081 维护服务）+ App「喊话」页。
- 间隔/抖动可调（最小 30 秒，服务端强制），消息一行一条轮播，支持「立即发一条」。
- 机器人离线时不空转，每 30 秒探一次。

---

## v5.5

### 变更
- 仓库通用化：移除全部个人信息（服务器地址、面板密码、账号名、具体服务器名）。
- 离线换号告警改为通用提示；默认「已保存服务器」列表清空。

---

## v5.4

### 新增
- **「版本」页独立**：ViaVersion 跨版本控制单独一页，版本改为**列表点选**，
  选中行变绿（`1.20.3-1.20.4` → 点亮 `1.20.4`；`Auto (...)` → 点亮「自动」）。
- 点版本时若跨版本是关的，自动帮你打开；`重连生效`一键 disconnect→connect。

---

## v5.3

### 修复
- 状态页「服务器」后面的版本号改为**实时 ViaVersion**（`dashboard.viaVersion`），
  不再显示代理自身版本。

---

## v5.2

### 新增
- 「功能」页加入 ViaVersion 控件（开关 + 版本 + 重连生效）。

---

## v5.1

### 修复
- 地图页崩溃：根因是**在后台线程读 EditText**（Android 禁止），改为 UI 线程先取值。
- 一次渲染图片上限 30 → 12，重建前释放旧 `ImageView`，`largeHeap`。

### 变更
- 日志每行加 `《(机器人账号)》` 前缀；附近玩家多行碎片拼成一行并丢弃 UUID。
- 移除内置的公网 IP 与面板密码，首次打开需自行填写。
- 密码框下方注明面板密码所在文件路径。

---

## v5.0

### 新增
- 地图功能：生成/刷新/单张删除/清空，缩略图放大。
- 功能模块全部汉化。

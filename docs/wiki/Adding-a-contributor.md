# 添一位贡献者

不写 Java，在本库放三样东西（ID 用小写英文加下划线，下面以 `<id>` 代）：

1. `src/main/resources/data/meridian_contributors/contributor/<id>.json`：这一位的数据。
2. `src/main/resources/assets/meridian_contributors/textures/entity/contributor/<id>.png`：64×64 宽臂玩家皮肤，含外层。
3. `src/main/resources/assets/meridian_contributors/lang/zh_cn.json` 和 `en_us.json` 里这一位的全部键，两份一一对上。

别的模组也能这样添：在自己模组里放 `data/<自己的命名空间>/contributor/<id>.json`，皮肤和 lang 放在自己模组的 `assets/<命名空间>/` 下，ID 就是 `<命名空间>:<id>`。本库的 GameTest 用测试模组里的 `meridian_contributors_gametest:probe` 验这一条。

## 数据

```json
{
  "name": "contributor.meridian_contributors.<id>.name",
  "skin": "meridian_contributors:textures/entity/contributor/<id>.png",
  "body": {"sex": "男", "age": "壮"},
  "actions": {
    "fireside": "<id>_fireside",
    "idle": ["<id>_<手势>", "…"],
    "talk": ["<id>_<手势>", "…"],
    "arrive": "<id>_<手势>",
    "leave": "<id>_<手势>",
    "flee": "<id>_<手势>",
    "held": "meridian_contributors:<道具>"
  },
  "occasions": [
    {
      "at": "meridian_story:night_campfire",
      "chance": 20,
      "rest_days": 3,
      "lines": "contributor.meridian_contributors.<id>.campfire",
      "groups": [{"from": 1, "talk": 3}, {"from": 2, "talk": 3}, {"from": 4, "talk": 4}],
      "gift": {"from": 5, "item": "meridian_contributors:<道具>", "gesture": "<id>_<手势>", "show_ticks": 16, "give_ticks": 40}
    }
  ],
  "pool": {"weight": 1},
  "roles": []
}
```

| 字段 | 意思 |
| --- | --- |
| `name` | 名字的翻译键，头上和聊天里显示 |
| `skin` | 皮肤贴图，`命名空间:textures/….png`，要在同一模组里 |
| `body` | 身份：`sex` 男/女，`age` 少/壮/老；群演池按调用方要的身份挑 |
| `actions` | 他自己的动作，都可以不写（不写就用公用火边坐、交谈收手）。名字是 PA-Mobs 的活计名、手势名（不带 `idle_`、`gesture_` 前缀），剪辑要先进 PA 的索引（见下文「动作」）。`fireside` 火边坐；`idle` 坐着隔一阵随机做的手势；`talk` 搭话时轮流做的手势；`arrive` 头一回见面走到火边、坐下前站着做的；`leave` 玩家走开时坐着做的；`flee` 见势不对起身后做的；`held` 主手拿的道具 ID（见下文「道具」） |
| `occasions` | 能出场的场合。`at` 是剧情认得的场合（现在只有 `meridian_story:night_campfire`）；`chance` 每夜几率（1–100）；`rest_days` 至少隔几夜再来；`lines` 台词键前缀；`groups` 见面分组：每组从第几次见面起（第一组必须从 1 起、往后递增），组里有几句搭话；`gift` 处熟了送玩家的东西，可以不写（见下文「送东西」） |
| `pool` | 群演池权重：0 不进池，1 和池里一张自带皮肤一样常见 |
| `roles` | 绑到剧情角色：`{"story": 场次 ID, "role": 角色名}` |

## 台词键

第 g 组（从 1 数）：

- `<lines>.<g>.arrive`：旁白，他从暗处走来。
- `<lines>.<g>.greet`：坐下后头一句。
- `<lines>.<g>.talk.1` … `talk.<n>`：玩家搭话，每次一句。
- `<lines>.<g>.leave`：玩家走开时他说的。
- `<lines>.<g>.gone`：旁白，天亮时人已不见。

哪一组都用：`<lines>.any.flee`（见势不对时说的）、`<lines>.any.flee_narr`（旁白，他溜进暗处）、`<lines>.any.busy`（这一组说完了还搭话）。

写了 `gift` 的多一句 `<lines>.any.gift`：他把东西递过来时说的。

缺哪一句、哪份语言，启动时报出来，进不了游戏。叙事句不出数字。

## 动作

每位的动作都要有自己的剪辑，不借别人的（日常通用的走、坐下这类除外）。剪辑在 PA 仓（Kizuna-Players-Animation）做，进 `player_anim_index.json`，只出玩家版（来客穿玩家皮肤、按玩家骨架演）：

- 火边坐 `fireside: "<名>"`：`idle_<名>_enter`（坐下）、`idle_<名>`（坐着循环）、`idle_<名>_exit`（起身），可选 `idle_<名>_exit_quick`（挨打快起）。
- 手势 `"<名>"`：`gesture_<名>`。坐着的手势首尾落在火边坐循环的基准姿势上；`arrive`、`flee` 是站着的，首尾落在平和垂手站上。
- 拿着道具的剪辑，索引条目 `hand` 写 `main`，按右手一直握着来做。

启动时本库用 PA-Mobs 的 `MobClipIndex.has` 核对每个名字，缺了报错。标签怎么变成动作见 PA-Mobs 的 `docs/npc-poses-cookbook.md`。

## 送东西

`occasions[].gift` 让这一位处熟以后送玩家一样东西，一辈子一次，记在玩家存档里（死后保留）：

| 字段 | 意思 |
| --- | --- |
| `from` | 第几次见面起送。玩家对火边的他动过手，就从那一回以后重新数 |
| `item` | 送的物品 ID，一般是他自己的道具 |
| `gesture` | 递东西的手势（不带 `gesture_` 前缀），要专门做一段，不借搭话、送客那几段；可以不写，只说话不比划 |
| `show_ticks`、`give_ticks` | 手势做到第几刻，东西出现在他副手、交到玩家手里（一秒 20 刻），不能晚过手势做完 |

够了次数的那回，玩家先跟他说过一句，再搭话他就递。东西交出去以前玩家走开六格以外，他揣回去，没算送过，再搭话还会递。背包满了掉在玩家脚边。

## 道具

手里拿的东西（昧妄的黑陶小葫芦这类）也只放数据：

1. `src/main/resources/data/meridian_contributors/contributor_prop/<道具>.json`，内容写 `{}`。
2. 物品模型 `assets/meridian_contributors/items/<道具>.json`（指向 `models/item/<道具>.json`），16×16 贴图 `assets/meridian_contributors/textures/item/<道具>.png`，图标单独画，不借别的物品的。
3. lang 里 `item.meridian_contributors.<道具>`（名字）和 `item.meridian_contributors.<道具>.lore`（一句说明，显示在提示里）。

道具注册成物品 `meridian_contributors:<道具>`，只是拿在手上的样子：没有用处，不进创造栏，没有配方，来客死了也不掉。条目的 `gift` 写了它，玩家才拿得到。

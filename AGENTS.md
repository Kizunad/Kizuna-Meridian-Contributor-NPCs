# 仓库协作约定

- 本仓是 Minecraft Java 版 26.2 的贡献者人物库：玩家贡献的人物，每位一份数据（皮肤、名字、身份、台词、在哪出场），由剧情附属 `meridian_story` 的 `StoryCast` 让他们出场。本仓硬依赖剧情，只有一个很小的加载器，**加一位贡献者不写 Java**，做法见 `docs/wiki/Adding-a-contributor.md`。
- 每位的人物卡（性格、说话风格、动作、外貌）先写进工作区的人物志，再按卡出皮肤、台词和动作；台词交 Gemini 4 起草，中英两份；皮肤照 NPC 皮肤流水线出、后脑不许画脸；人物专属动作每段都要自己的剪辑，不借别人的（日常坐、走可以用公共动作池）。
- 条目校验不过（皮肤不在、不是 64×64、名字或任一台词键中英缺一份、场合剧情不认得）启动就报错，不静默跳过。
- Meridian 各附属按完整装配运行；不得添加缺少必需附属时的替代路径、降级或可选依赖判断。
- 简体中文沟通、文档与函数内意图注释；公开标识符用英文。命名、换行和注释密度与相邻代码保持一致。
- 文档唯一编辑源为 `docs/wiki/`，README 仅作入口。交付执行单测、Fabric GameTest、Xvfb 客户端实拍、文档引用检查和 `git diff --check`。
- 未获授权不提交、推送或远端建仓。许可为 PolyForm Noncommercial 1.0.0，保留第三方许可。

## 构建和测试

构建、测试一律走工作区的 `kz`（`~/Code/Kizuna-remote-session/scripts/kz`），不直接运行 `./gradlew`。细则以 `~/Code/Kizuna-remote-session/handoff/codex-worker-rules.md` 为准，动手前先读。

- 单测、构建和服务端 GameTest：`kz test ~/Code/<本仓的 worktree>`（剧情的登记入口还在剧情的 worktree 时加 `--with ~/Code/<剧情的 worktree>`）
- 客户端实拍：`kz client ~/Code/<本仓的 worktree> campfire`
- 要自己写 Gradle 参数时：`kz gradle ~/Code/<本仓的 worktree> -- <参数>`
- 不提交、不推送；在自己的 worktree（`~/Code/wt-*`）里改，不改主目录。

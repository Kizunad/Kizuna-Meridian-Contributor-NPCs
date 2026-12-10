# Kizuna-Meridian-Contributor-NPCs

经脉 - 贡献者人物库，适用于 Minecraft Java 26.2。玩家贡献的人物各是一份数据，由剧情附属在夜里的篝火边、群演里、或指定的剧情角色上让他们出场。见[人物库与出场](docs/wiki/Home.md)，加一位见[添一位贡献者](docs/wiki/Adding-a-contributor.md)。

## 构建与测试

不需要维护者用的 kz 脚本。装好 JDK 25，把 [Kizuna-Meridian-Mod-Framework](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework) 和本仓克隆到同一个目录，在本仓目录运行：

```sh
python3 ../Kizuna-Meridian-Mod-Framework/scripts/siblings.py
./gradlew test
```

`siblings.py` 克隆缺的兄弟仓，并编好编译时要读的别的仓 JAR。GameTest、客户端验收和提 PR 的约定见[参与开发](https://github.com/Kizunad/Kizuna-Meridian-Mod-Framework/blob/main/CONTRIBUTING.md)。

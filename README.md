# ani-rss-plugin

`ani-rss` 官方外部插件聚合工程，用于扩展内置下载器等能力（要求 JDK 25+，`ani-rss >= 4.0.0`）。

## 模块列表

| 模块                    | 说明                                                                                         | 产物文件名                  |
|:------------------------|:---------------------------------------------------------------------------------------------|:----------------------------|
| `ani-rss-plugin-gopeed` | [Gopeed（够快下载器）](https://gopeed.com) 下载器插件，支持 Basic Auth 与 `X-Api-Token` 鉴权 | `ani-rss-plugin-gopeed.jar` |

## 安装与使用

1. 将编译好的插件 JAR（如 `ani-rss-plugin-gopeed.jar`）放入 `ani-rss` 配置目录下的 `plugins/` 文件夹（如
   `config/plugins/`）。
2. 重启 `ani-rss`，启动日志中出现 `已装载插件 ...` 与 `注册下载器插件 ...` 即表示加载成功。
    - 也可配合 Spring Boot 原生参数启动：`java -Dloader.path=./plugins -jar ani-rss.jar`。
3. 打开 WebUI，前往 **设置 → 下载**，即可在下载器列表中选择带「插件」徽标的下载器并测试连接。

## 本地编译

插件依赖主程序产出的标准类库包（`ani-rss-application` 的 `lib` classifier），编译前需先将主工程安装到本地 Maven 仓库：

```bash
# 1. 在 ani-rss 主工程根目录安装 lib 依赖（可跳过前端构建与测试）
mvn install -DskipTests -Dskip.installnodeandpnpm=true -Dskip.pnpm=true

# 2. 在 ani-rss-plugin 目录编译打包全部插件
cd ani-rss-plugin
mvn clean package
```

编译产物统一输出至 `dist/<artifactId>.jar`。

## `plugin.json` 清单规范

每个插件 JAR 根目录（`src/main/resources/plugin.json`）应包含 `plugin.json`，用于记录插件信息、GitHub Release 更新源以及最低
`ani-rss` 版本限制：

```json
{
  "name": "Gopeed",
  "description": "Gopeed（够快下载器）下载器插件",
  "owner": "wushuo894",
  "repo": "ani-rss-plugin",
  "version": "${project.version}",
  "filename": "${project.artifactId}.jar",
  "minVersion": "${ani-rss.version}"
}
```

| 字段          | 说明                                                           |
|:--------------|:---------------------------------------------------------------|
| `name`        | 插件名称                                                       |
| `description` | 插件简介                                                       |
| `owner`       | GitHub 仓库所有者                                              |
| `repo`        | GitHub 仓库名                                                  |
| `version`     | 插件当前版本号                                                 |
| `filename`    | GitHub Release 附件中对应的 JAR 文件名（需与发布附件完全一致） |
| `minVersion`  | 要求的最低 `ani-rss` 版本，低于该版本时主程序将自动跳过加载    |

## 开发新下载器插件

1. 在 `ani-rss-plugin/pom.xml` 的 `<modules>` 中新增子模块目录。
2. 子模块 `pom.xml` 只需继承父工程：
   ```xml
   <parent>
       <groupId>ani.rss</groupId>
       <artifactId>ani-rss-plugin</artifactId>
       <version>4.0.0</version>
   </parent>
   <artifactId>ani-rss-plugin-xxx</artifactId>
   ```
3. 在 `ani.rss.download` 包下新建下载器类，实现 `BaseDownload` 接口并标注 `@Component`（类名即为 WebUI 显示的下载器名称）。
4. 在 `src/main/resources/plugin.json` 中填写插件清单。
5. 执行 `mvn clean package` 打包并放入 `plugins/` 目录即可。

## 开发 WebUI 插件

插件同样支持替换或扩展前端静态页面：

1. 将构建好的前端静态资源（含 `index.html` 与 `assets/`）放到插件 JAR 的 `META-INF/resources/` 目录（对应 Maven 模块中的 `src/main/resources/META-INF/resources/`）。
2. 在 JAR 根目录放置标准 `plugin.json`。
3. 安装该 JAR 到 `plugins/` 并重启后，`ani-rss` 会自动优先挂载插件内的 `META-INF/resources/` 静态资源，卸载并重启即可恢复默认内置 WebUI。

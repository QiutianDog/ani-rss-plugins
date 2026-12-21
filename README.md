# ani-rss-plugins

`ani-rss` 官方外部插件聚合工程，用于扩展下载器、通知渠道、WebUI 等能力（要求 JDK 25+，`ani-rss >= 4.0.0`）。

## 模块列表

| 模块                            | 类型           | 说明                                                                                         | 产物文件名                          |
|:--------------------------------|:---------------|:---------------------------------------------------------------------------------------------|:------------------------------------|
| `ani-rss-plugin-gopeed`         | `download`     | [Gopeed（够快下载器）](https://gopeed.com) 下载器插件，支持 Basic Auth 与 `X-Api-Token` 鉴权 | `ani-rss-plugin-gopeed.jar`         |
| `ani-rss-plugin-deluge`         | `download`     | Deluge Web UI JSON-RPC 下载器插件，支持种子/磁力下载、删除、重命名与修改路径                 | `ani-rss-plugin-deluge.jar`         |
| `ani-rss-plugin-feishu`         | `notification` | 飞书自定义群机器人通知插件，支持普通文本与 HmacSHA256 签名校验                               | `ani-rss-plugin-feishu.jar`         |
| `ani-rss-plugin-wecom`          | `notification` | 企业微信群机器人通知插件，支持纯文本与 Markdown 消息                                         | `ani-rss-plugin-wecom.jar`          |
| `ani-rss-plugin-dingtalk`       | `notification` | 钉钉自定义群机器人通知插件，支持纯文本、Markdown 与 HmacSHA256 加签                          | `ani-rss-plugin-dingtalk.jar`       |
| `ani-rss-plugin-discord`        | `notification` | Discord Webhook 通知插件，支持纯文本与带封面图的 Embed 富文本卡片                            | `ani-rss-plugin-discord.jar`        |
| `ani-rss-plugin-ntfy`           | `notification` | ntfy 推送通知插件，支持官方/自托管、Token/Basic 鉴权、优先级与标签                           | `ani-rss-plugin-ntfy.jar`           |
| `ani-rss-plugin-gotify`         | `notification` | Gotify 自托管推送通知插件，支持 App Token 鉴权与消息优先级                                   | `ani-rss-plugin-gotify.jar`         |
| `ani-rss-plugin-pushplus`       | `notification` | PushPlus（推送加）通知插件，支持多种模板、渠道与群组编码                                     | `ani-rss-plugin-pushplus.jar`       |
| `ani-rss-plugin-serverchan-max` | `notification` | Server酱 Max 通知插件，支持 `scx-uid-token` 自动路由、Markdown、封面与多标签                 | `ani-rss-plugin-serverchan-max.jar` |
| `ani-rss-plugin-plex`           | `notification` | Plex 媒体库刷新通知插件，支持指定媒体库名称/ID、延迟刷新与强制刷新元数据                     | `ani-rss-plugin-plex.jar`           |
| `ani-rss-plugin-desktop`        | `notification` | `ani-rss-desktop` 系统原生通知插件，零配置自动连接桌面端，支持番剧封面与静音模式             | `ani-rss-plugin-desktop.jar`        |

## 安装与使用

### 方式一：WebUI 插件市场（推荐）

1. 打开 `ani-rss` WebUI，前往 **设置 → 插件**。
2. 从插件源浏览并点击安装，或点击 **上传插件** 直接上传本地 `.jar` 文件。
3. 安装、更新或卸载插件后，按页面提示重启 `ani-rss` 即可生效。

### 方式二：手动放置 JAR

1. 将插件 JAR（如 `ani-rss-plugin-gopeed.jar`）放入 `ani-rss` 配置目录下的 `plugins/` 文件夹（如 `config/plugins/`）。
2. 重启 `ani-rss`，启动日志中出现插件加载与注册日志即表示加载成功。

### 使用入口

- **下载器插件**：前往 **设置 → 下载**，在下载器列表中选择带「插件」徽标的下载器并测试连接。
- **通知插件**：前往 **设置 → 通知**，新增通知并选择 **插件** 类型，选择已安装的通知插件并填写表单后即可测试发送。
- **WebUI 插件**：安装并重启后自动生效；卸载并重启即可恢复默认内置 WebUI。

## 本地编译

插件依赖主程序产出的标准类库包（`ani-rss-application` 的 `lib` classifier），编译前需先将主工程安装到本地 Maven 仓库：

```bash
# 1. 在 ani-rss 主工程根目录安装 lib 依赖（可跳过前端构建与测试）
mvn install -DskipTests -Dskip.installnodeandpnpm=true -Dskip.pnpm=true

# 2. 在 ani-rss-plugins 目录编译打包全部插件
cd ani-rss-plugins
mvn clean package
```

编译产物统一输出至 `dist/<artifactId>.jar`。

## `plugin.json` 清单规范

每个插件 JAR 根目录（`src/main/resources/plugin.json`）应包含 `plugin.json`，用于声明插件元信息、类型、GitHub Release 更新源、最低
`ani-rss` 版本限制以及扩展参数：

```json
{
  "name": "Gopeed",
  "description": "Gopeed（够快下载器）下载器插件",
  "owner": "wushuo894",
  "repo": "ani-rss-plugins",
  "version": "${plugin.version}",
  "filename": "${project.artifactId}.jar",
  "minVersion": "${minVersion}",
  "type": "download"
}
```

| 字段          | 必填 | 说明                                                                                                |
|:--------------|:----:|:----------------------------------------------------------------------------------------------------|
| `name`        |  是  | 插件名称                                                                                            |
| `description` |  是  | 插件简介                                                                                            |
| `owner`       |  是  | GitHub 仓库所有者                                                                                   |
| `repo`        |  是  | GitHub 仓库名                                                                                       |
| `version`     |  是  | 插件自身版本号（如 `1.0.0`，通过子模块 `<plugin.version>` 属性注入）                                |
| `filename`    |  是  | GitHub Release 附件中对应的 JAR 文件名（需与发布附件完全一致）                                      |
| `minVersion`  |  是  | 要求的最低 `ani-rss` 版本（通过父工程 `${project.version}` 注入），低于该版本时主程序将自动跳过加载 |
| `type`        |  是  | 插件类型：`download`（下载器）、`notification`（通知）、`webui`（WebUI）                            |
| `params`      |  否  | 插件扩展参数对象（如通知插件通过 `params.fields` 声明前端配置表单）                                 |

## 开发新插件

### 公共步骤

1. 在 `ani-rss-plugins/pom.xml` 的 `<modules>` 中新增子模块目录。
2. 子模块 `pom.xml` 继承父工程并声明独立的 `<plugin.version>`：
   ```xml
   <parent>
       <groupId>ani.rss</groupId>
       <artifactId>ani-rss-plugins</artifactId>
       <version>1.0.0</version>
   </parent>

   <properties>
       <plugin.version>1.0.0</plugin.version>
   </properties>

   <artifactId>ani-rss-plugin-xxx</artifactId>
   ```
3. 在 `src/main/resources/plugin.json` 中填写插件清单。
4. 执行 `mvn clean package` 打包，产物位于 `dist/ani-rss-plugin-xxx.jar`。

### 开发下载器插件（`type: "download"`）

1. 在 `ani.rss.download` 包下新建下载器类，实现 `BaseDownload` 接口并标注 `@Component`（类名即为 WebUI 显示的下载器名称）。
2. 在 `plugin.json` 中设置 `"type": "download"`。

### 开发通知插件（`type: "notification"`）

通知插件无需编写任何前端代码，主程序会根据 `plugin.json` 中的 `params.fields` 自动渲染配置表单：

1. 在 `ani.rss.notification` 包下新建通知类，实现 `BaseNotification` 接口并标注 `@Component`。
2. 在 `send(NotificationConfig, Ani, String, NotificationStatusEnum)` 中通过 `notificationConfig.getPluginParams()`
   读取用户填写的表单参数。
3. 在 `plugin.json` 中设置 `"type": "notification"`，并在 `params.fields` 中声明表单项：
   ```json
   {
     "name": "飞书机器人",
     "description": "飞书自定义群机器人通知插件，支持普通文本与签名校验。",
     "owner": "wushuo894",
     "repo": "ani-rss-plugins",
     "version": "${plugin.version}",
     "filename": "${project.artifactId}.jar",
     "minVersion": "${minVersion}",
     "type": "notification",
     "params": {
       "fields": [
         {
           "key": "webhook",
           "label": "Webhook 地址",
           "type": "text",
           "required": true,
           "placeholder": "https://open.feishu.cn/open-apis/bot/v2/hook/xxxx"
         },
         {
           "key": "secret",
           "label": "签名密钥",
           "type": "password",
           "placeholder": "可选，若飞书机器人开启签名校验请填写"
         },
         {
           "key": "title",
           "label": "消息标题",
           "type": "text",
           "default": "ANI-RSS 通知",
           "placeholder": "ANI-RSS 通知"
         }
       ]
     }
   }
   ```

`params.fields` 单项支持的字段属性：

| 属性          | 说明                                                                                       |
|:--------------|:-------------------------------------------------------------------------------------------|
| `key`         | 参数键名，对应 `notificationConfig.getPluginParams()` 中的 key                             |
| `label`       | 表单显示标签（缺省时使用 `key`）                                                           |
| `type`        | 控件类型，支持 `text`、`password`、`textarea`、`number`、`switch`、`select`（默认 `text`） |
| `required`    | 是否必填（布尔值）                                                                         |
| `default`     | 默认值，新增配置或切换插件时自动填充                                                       |
| `placeholder` | 输入框占位提示                                                                             |
| `desc`        | 字段下方辅助说明文案                                                                       |
| `min` / `max` | `number` 类型的最小 / 最大值                                                               |
| `options`     | `select` 类型的选项数组，支持字符串或 `{ "label": "...", "value": "..." }` 对象            |

### 开发 WebUI 插件（`type: "webui"`）

1. 将构建好的前端静态资源（含 `index.html` 与 `assets/`）放到插件 JAR 的 `META-INF/resources/` 目录（注意对该目录关闭 Maven
   资源过滤 `<filtering>false</filtering>`，避免破坏二进制或 JS 文件）。
2. 在 JAR 根目录放置 `plugin.json` 并设置 `"type": "webui"`。
3. 同一时间仅允许安装一个 WebUI 插件，在插件市场安装或上传新的 WebUI 插件时会自动移除旧的 WebUI 插件；卸载并重启即可恢复默认内置
   WebUI。

package ani.rss.download;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.Config;
import ani.rss.entity.Item;
import ani.rss.entity.gopeed.GopeedCreateTaskReq;
import ani.rss.entity.gopeed.GopeedResult;
import ani.rss.entity.gopeed.GopeedTask;
import ani.rss.entity.torrent.TorrentsInfo;
import ani.rss.util.basic.HttpReq;
import ani.rss.util.other.ConfigUtil;
import ani.rss.util.other.TorrentUtil;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import com.google.gson.reflect.TypeToken;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.lang.reflect.Type;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * Gopeed（够快下载器）下载器插件
 * <p>
 * 打包后将 JAR 放入配置目录的 plugins/ 文件夹即可由主程序自动加载，
 * 也可配合 Spring Boot 原生参数 -Dloader.path=./plugins 加载。
 * API 文档: https://docs.gopeed.com
 */
@Slf4j
@Component
public class Gopeed implements BaseDownload {

    private static final Type TASK_LIST_RESULT_TYPE = new TypeToken<GopeedResult<List<GopeedTask>>>() {
    }.getType();

    @Override
    public Boolean login(Boolean test, Config config) {
        String host = getParam(config, "gopeed-host");
        if (StrUtil.isBlank(host)) {
            log.warn("Gopeed 未配置地址");
            return false;
        }
        try {
            GopeedResult<?> res = applyAuth(HttpReq.get(apiUrl(host, "/api/v1/info")), config)
                    .thenFunction(r -> {
                        HttpReq.assertStatus(r);
                        return GsonStatic.fromJson(r.body(), GopeedResult.class);
                    });
            return Objects.nonNull(res) && res.isOk();
        } catch (Exception e) {
            log.error("连接 Gopeed 失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public List<TorrentsInfo> getTorrentsInfos() {
        Config config = ConfigUtil.CONFIG;
        String host = getParam(config, "gopeed-host");
        try {
            GopeedResult<List<GopeedTask>> res = applyAuth(HttpReq.get(apiUrl(host, "/api/v1/tasks")), config)
                    .thenFunction(r -> {
                        HttpReq.assertStatus(r);
                        return GsonStatic.fromJson(r.body(), TASK_LIST_RESULT_TYPE);
                    });
            if (Objects.isNull(res) || !res.isOk() || CollUtil.isEmpty(res.getData())) {
                return Collections.emptyList();
            }
            return res.getData()
                    .stream()
                    .filter(Objects::nonNull)
                    .map(GopeedTask::toTorrentsInfo)
                    .toList();
        } catch (Exception e) {
            log.error("获取 Gopeed 任务列表失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    @Override
    public Boolean download(Ani ani, Item item, String savePath, File torrentFile) {
        Config config = ConfigUtil.CONFIG;
        String host = getParam(config, "gopeed-host");
        try {
            // 复用主程序工具将 .torrent / .txt 统一转为磁力链接
            String magnet = TorrentUtil.getMagnet(torrentFile);
            GopeedCreateTaskReq body = new GopeedCreateTaskReq()
                    .setReq(new GopeedCreateTaskReq.Request().setUrl(magnet))
                    .setOpts(new GopeedCreateTaskReq.Options().setPath(savePath));

            GopeedResult<?> res = applyAuth(HttpReq.post(apiUrl(host, "/api/v1/tasks")), config)
                    .body(GsonStatic.toJson(body))
                    .thenFunction(r -> {
                        HttpReq.assertStatus(r);
                        return GsonStatic.fromJson(r.body(), GopeedResult.class);
                    });
            return Objects.nonNull(res) && res.isOk();
        } catch (Exception e) {
            log.error("Gopeed 添加任务失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public Boolean delete(TorrentsInfo torrentsInfo, Boolean deleteFiles) {
        Config config = ConfigUtil.CONFIG;
        String host = getParam(config, "gopeed-host");
        String id = StrUtil.blankToDefault(torrentsInfo.getId(), torrentsInfo.getHash());
        if (StrUtil.isBlank(id)) {
            return false;
        }
        try {
            String path = "/api/v1/tasks/" + id + "?force=" + Boolean.TRUE.equals(deleteFiles);
            GopeedResult<?> res = applyAuth(HttpReq.delete(apiUrl(host, path)), config)
                    .thenFunction(r -> {
                        HttpReq.assertStatus(r);
                        return GsonStatic.fromJson(r.body(), GopeedResult.class);
                    });
            return Objects.nonNull(res) && res.isOk();
        } catch (Exception e) {
            log.error("Gopeed 删除任务失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public Boolean rename(TorrentsInfo torrentsInfo) {
        // Gopeed 暂不提供任务内单文件重命名接口
        return false;
    }

    @Override
    public Boolean addTags(TorrentsInfo torrentsInfo, String tags) {
        // Gopeed 无原生标签概念
        return false;
    }

    @Override
    public void updateTrackers(Set<String> trackers) {
        // 可按需通过 PUT /api/v1/config 更新 BT Tracker 配置
    }

    @Override
    public void setSavePath(TorrentsInfo torrentsInfo, String path) {
        // Gopeed 暂不支持运行后修改已创建任务的保存目录
    }

    /**
     * 兼容 Gopeed Basic Auth（用户名+密码）与 API Token（仅填密码字段）两种鉴权方式
     */
    private HttpRequest applyAuth(HttpRequest request, Config config) {
        String username = getParam(config, "gopeed-username");
        String password = getParam(config, "gopeed-password");
        if (StrUtil.isNotBlank(username) && StrUtil.isNotBlank(password)) {
            request.basicAuth(username, password);
        } else if (StrUtil.isNotBlank(password)) {
            request.header("X-Api-Token", password);
        }
        return request;
    }

    /**
     * 从下载插件自定义参数中读取字符串配置
     */
    private String getParam(Config config, String key) {
        if (Objects.isNull(config)) {
            return "";
        }
        Map<String, Object> params = config.getDownloadPluginParams();
        if (Objects.isNull(params)) {
            return "";
        }
        Object value = params.get(key);
        return Objects.isNull(value) ? "" : value.toString().trim();
    }

    private String apiUrl(String host, String path) {
        return StrUtil.removeSuffix(host.trim(), "/") + path;
    }
}

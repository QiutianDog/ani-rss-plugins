package ani.rss.download;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.Config;
import ani.rss.entity.Item;
import ani.rss.entity.torrent.TorrentsInfo;
import ani.rss.enums.TorrentsStateEnum;
import ani.rss.util.basic.HttpReq;
import ani.rss.util.other.ConfigUtil;
import ani.rss.util.other.TorrentUtil;
import cn.hutool.core.codec.Base64;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.http.HttpRequest;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.net.HttpCookie;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Collectors;

/**
 * Deluge Web UI JSON-RPC 下载器插件
 */
@Slf4j
@Component
public class Deluge implements BaseDownload {

    private static final AtomicInteger RPC_ID = new AtomicInteger(1);

    private static final List<String> STATUS_FIELDS = List.of(
            "hash", "name", "state", "save_path", "total_done", "total_size", "progress", "files", "label"
    );

    /**
     * 缓存 Deluge Web UI 登录后的 Cookie 会话
     */
    private volatile String sessionCookie = "";

    @Override
    public Boolean login(Boolean test, Config config) {
        String host = getParam(config, "deluge-host");
        if (StrUtil.isBlank(host)) {
            log.warn("Deluge 未配置地址");
            return false;
        }
        String password = getParam(config, "deluge-password");
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("id", RPC_ID.getAndIncrement());
            payload.put("method", "auth.login");
            payload.put("params", List.of(password));

            return HttpReq.post(rpcUrl(host))
                    .body(GsonStatic.toJson(payload))
                    .thenFunction(res -> {
                        HttpReq.assertStatus(res);
                        JsonObject json = GsonStatic.fromJson(res.body(), JsonObject.class);
                        boolean ok = Objects.nonNull(json)
                                && json.has("result")
                                && !json.get("result").isJsonNull()
                                && json.get("result").getAsBoolean();
                        if (!ok) {
                            log.error("Deluge 登录失败: {}", res.body());
                            return false;
                        }
                        List<HttpCookie> cookies = res.getCookies();
                        if (CollUtil.isNotEmpty(cookies)) {
                            sessionCookie = cookies.stream()
                                    .map(c -> c.getName() + "=" + c.getValue())
                                    .collect(Collectors.joining("; "));
                        }
                        return true;
                    });
        } catch (Exception e) {
            log.error("连接 Deluge 失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public List<TorrentsInfo> getTorrentsInfos() {
        Config config = ConfigUtil.CONFIG;
        try {
            JsonElement result = callRpc(config, "core.get_torrents_status", List.of(Map.of(), STATUS_FIELDS));
            if (Objects.isNull(result) || !result.isJsonObject()) {
                return Collections.emptyList();
            }
            List<TorrentsInfo> list = new ArrayList<>();
            JsonObject torrents = result.getAsJsonObject();
            for (Map.Entry<String, JsonElement> entry : torrents.entrySet()) {
                JsonElement val = entry.getValue();
                if (Objects.isNull(val) || !val.isJsonObject()) {
                    continue;
                }
                list.add(toTorrentsInfo(entry.getKey(), val.getAsJsonObject()));
            }
            return list;
        } catch (Exception e) {
            log.error("获取 Deluge 任务列表失败: {}", e.getMessage());
            return Collections.emptyList();
        }
    }

    @Override
    public Boolean download(Ani ani, Item item, String savePath, File torrentFile) {
        Config config = ConfigUtil.CONFIG;
        try {
            Map<String, Object> options = new LinkedHashMap<>();
            if (StrUtil.isNotBlank(savePath)) {
                options.put("download_location", savePath);
            }
            Integer ratioLimit = config.getRatioLimit();
            if (Objects.nonNull(ratioLimit) && ratioLimit >= 0) {
                options.put("stop_at_ratio", true);
                options.put("stop_ratio", ratioLimit);
            }
            Long dlLimit = config.getDlLimit();
            if (Objects.nonNull(dlLimit) && dlLimit > 0) {
                options.put("max_download_speed", dlLimit);
            }
            Long upLimit = config.getUpLimit();
            if (Objects.nonNull(upLimit) && upLimit > 0) {
                options.put("max_upload_speed", upLimit);
            }

            JsonElement result;
            if (Objects.nonNull(torrentFile) && torrentFile.exists() && "torrent".equalsIgnoreCase(FileUtil.extName(torrentFile))) {
                String base64 = Base64.encode(FileUtil.readBytes(torrentFile));
                result = callRpc(config, "core.add_torrent_file", List.of(torrentFile.getName(), base64, options));
            } else {
                String magnet = TorrentUtil.getMagnet(torrentFile);
                result = callRpc(config, "core.add_torrent_magnet", List.of(magnet, options));
            }

            if (Objects.isNull(result) || result.isJsonNull()) {
                return false;
            }

            String hash = result.getAsString();
            if (StrUtil.isNotBlank(hash)) {
                List<String> tags = newTags(ani, item);
                if (CollUtil.isNotEmpty(tags)) {
                    // Deluge Label 插件仅支持单标签，默认取第一个主标签（ani-rss）
                    trySetLabel(config, hash, tags.getFirst());
                }
            }
            return StrUtil.isNotBlank(hash);
        } catch (Exception e) {
            log.error("Deluge 添加任务失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public Boolean delete(TorrentsInfo torrentsInfo, Boolean deleteFiles) {
        Config config = ConfigUtil.CONFIG;
        String hash = StrUtil.blankToDefault(torrentsInfo.getHash(), torrentsInfo.getId());
        if (StrUtil.isBlank(hash)) {
            return false;
        }
        try {
            JsonElement result = callRpc(config, "core.remove_torrent", List.of(hash, Boolean.TRUE.equals(deleteFiles)));
            return Objects.nonNull(result) && !result.isJsonNull() && result.getAsBoolean();
        } catch (Exception e) {
            log.error("Deluge 删除任务失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public Boolean rename(TorrentsInfo torrentsInfo) {
        Config config = ConfigUtil.CONFIG;
        String hash = StrUtil.blankToDefault(torrentsInfo.getHash(), torrentsInfo.getId());
        String reName = torrentsInfo.getName();
        if (StrUtil.isBlank(hash) || StrUtil.isBlank(reName)) {
            return false;
        }
        try {
            JsonElement statusEl = callRpc(config, "core.get_torrent_status", List.of(hash, List.of("files")));
            if (Objects.isNull(statusEl) || !statusEl.isJsonObject()) {
                return false;
            }
            JsonArray files = statusEl.getAsJsonObject().getAsJsonArray("files");
            if (Objects.isNull(files) || files.isEmpty()) {
                return false;
            }
            List<List<Object>> renamePairs = new ArrayList<>();
            for (JsonElement fileEl : files) {
                if (Objects.isNull(fileEl) || !fileEl.isJsonObject()) {
                    continue;
                }
                JsonObject fileObj = fileEl.getAsJsonObject();
                int index = getInt(fileObj, "index", -1);
                String path = getStr(fileObj, "path");
                if (index < 0 || StrUtil.isBlank(path)) {
                    continue;
                }
                String newName = getFileReName(path, reName);
                if (!path.equals(newName)) {
                    renamePairs.add(List.of(index, newName));
                }
            }
            if (CollUtil.isEmpty(renamePairs)) {
                return true;
            }
            callRpc(config, "core.rename_files", List.of(hash, renamePairs));
            return true;
        } catch (Exception e) {
            log.error("Deluge 重命名失败: {}", e.getMessage());
            return false;
        }
    }

    @Override
    public Boolean addTags(TorrentsInfo torrentsInfo, String tags) {
        Config config = ConfigUtil.CONFIG;
        String hash = StrUtil.blankToDefault(torrentsInfo.getHash(), torrentsInfo.getId());
        if (StrUtil.isBlank(hash) || StrUtil.isBlank(tags)) {
            return false;
        }
        return trySetLabel(config, hash, tags.trim());
    }

    @Override
    public void updateTrackers(Set<String> trackers) {
        // Deluge 无全局自动追加 Trackers 的原生配置项
    }

    @Override
    public void setSavePath(TorrentsInfo torrentsInfo, String path) {
        Config config = ConfigUtil.CONFIG;
        String hash = StrUtil.blankToDefault(torrentsInfo.getHash(), torrentsInfo.getId());
        if (StrUtil.isBlank(hash) || StrUtil.isBlank(path)) {
            return;
        }
        try {
            callRpc(config, "core.move_storage", List.of(List.of(hash), path));
        } catch (Exception e) {
            log.error("Deluge 修改保存路径失败: {}", e.getMessage());
        }
    }

    /**
     * 尝试通过 Deluge Label 插件设置标签（未启用 Label 插件时静默忽略）
     */
    private boolean trySetLabel(Config config, String hash, String rawLabel) {
        // Deluge Label 仅允许小写字母、数字、下划线和短横线
        String label = rawLabel.toLowerCase().replaceAll("[^a-z0-9_-]", "");
        if (StrUtil.isBlank(label)) {
            return false;
        }
        try {
            try {
                callRpc(config, "label.add", List.of(label));
            } catch (Exception ignored) {
                // 标签已存在时会报错，忽略即可
            }
            callRpc(config, "label.set_torrent", List.of(hash, label));
            return true;
        } catch (Exception e) {
            log.debug("Deluge 设置 Label 跳过（可能未启用 Label 插件）: {}", e.getMessage());
            return false;
        }
    }

    /**
     * 调用 Deluge JSON-RPC，若会话失效则自动重新登录重试一次
     */
    private JsonElement callRpc(Config config, String method, List<Object> params) {
        if (StrUtil.isBlank(sessionCookie)) {
            login(false, config);
        }
        JsonObject response = executeRpc(config, method, params);
        if (isNotAuthenticated(response)) {
            if (Boolean.TRUE.equals(login(false, config))) {
                response = executeRpc(config, method, params);
            }
        }
        if (Objects.isNull(response)) {
            throw new IllegalStateException("Deluge RPC 返回为空");
        }
        JsonElement error = response.get("error");
        if (Objects.nonNull(error) && !error.isJsonNull()) {
            throw new IllegalStateException("Deluge RPC 错误: " + error);
        }
        return response.get("result");
    }

    private JsonObject executeRpc(Config config, String method, List<Object> params) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", RPC_ID.getAndIncrement());
        payload.put("method", method);
        payload.put("params", params);

        HttpRequest req = HttpReq.post(rpcUrl(getParam(config, "deluge-host")))
                .body(GsonStatic.toJson(payload));
        if (StrUtil.isNotBlank(sessionCookie)) {
            req.header("Cookie", sessionCookie);
        }
        return req.thenFunction(res -> {
            HttpReq.assertStatus(res);
            return GsonStatic.fromJson(res.body(), JsonObject.class);
        });
    }

    private boolean isNotAuthenticated(JsonObject response) {
        if (Objects.isNull(response) || !response.has("error") || response.get("error").isJsonNull()) {
            return false;
        }
        String err = response.get("error").toString().toLowerCase();
        return err.contains("not authenticated") || err.contains("code\":1");
    }

    private TorrentsInfo toTorrentsInfo(String key, JsonObject obj) {
        String hash = StrUtil.blankToDefault(getStr(obj, "hash"), key);
        String name = getStr(obj, "name");
        String savePath = getStr(obj, "save_path");
        String state = getStr(obj, "state");
        String label = getStr(obj, "label");
        long totalDone = getLong(obj, "total_done", 0L);
        long totalSize = getLong(obj, "total_size", 0L);
        double progress = getDouble(obj, "progress", 0.0);

        List<String> files = new ArrayList<>();
        JsonArray fileArr = obj.getAsJsonArray("files");
        if (Objects.nonNull(fileArr)) {
            for (JsonElement el : fileArr) {
                if (Objects.nonNull(el) && el.isJsonObject()) {
                    String path = getStr(el.getAsJsonObject(), "path");
                    if (StrUtil.isNotBlank(path)) {
                        files.add(path);
                    }
                }
            }
        }

        TorrentsInfo info = new TorrentsInfo()
                .setId(hash)
                .setHash(hash)
                .setName(name)
                .setSavePath(savePath)
                .setState(mapState(state, progress))
                .setTagList(StrUtil.isNotBlank(label) ? List.of(label) : Collections.emptyList())
                .setFilesSupplier(() -> files);

        info.progress(totalDone, totalSize);
        return info;
    }

    private TorrentsStateEnum mapState(String state, double progress) {
        boolean done = progress >= 100.0;
        if (StrUtil.isBlank(state)) {
            return TorrentsStateEnum.unknown;
        }
        return switch (state) {
            case "Seeding" -> TorrentsStateEnum.uploading;
            case "Downloading" -> TorrentsStateEnum.downloading;
            case "Paused" -> done ? TorrentsStateEnum.stoppedUP : TorrentsStateEnum.stoppedDL;
            case "Queued" -> done ? TorrentsStateEnum.queuedUP : TorrentsStateEnum.queuedDL;
            case "Checking" -> done ? TorrentsStateEnum.checkingUP : TorrentsStateEnum.checkingDL;
            case "Allocating" -> TorrentsStateEnum.allocating;
            case "Moving" -> TorrentsStateEnum.moving;
            case "Error" -> TorrentsStateEnum.error;
            default -> TorrentsStateEnum.unknown;
        };
    }

    private String rpcUrl(String host) {
        String base = StrUtil.removeSuffix(host.trim(), "/");
        return base.endsWith("/json") ? base : base + "/json";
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

    private String getStr(JsonObject obj, String key) {
        JsonElement el = obj.get(key);
        if (Objects.isNull(el) || el.isJsonNull()) {
            return "";
        }
        return el.getAsString();
    }

    private int getInt(JsonObject obj, String key, int def) {
        JsonElement el = obj.get(key);
        if (Objects.isNull(el) || el.isJsonNull()) {
            return def;
        }
        return el.getAsInt();
    }

    private long getLong(JsonObject obj, String key, long def) {
        JsonElement el = obj.get(key);
        if (Objects.isNull(el) || el.isJsonNull()) {
            return def;
        }
        return el.getAsLong();
    }

    private double getDouble(JsonObject obj, String key, double def) {
        JsonElement el = obj.get(key);
        if (Objects.isNull(el) || el.isJsonNull()) {
            return def;
        }
        return el.getAsDouble();
    }
}

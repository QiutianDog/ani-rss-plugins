package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.thread.ThreadUtil;
import cn.hutool.core.util.StrUtil;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * Plex 媒体库刷新通知插件
 */
@Slf4j
@Component
public class PlexRefreshNotification implements BaseNotification {

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        // 测试时跳过延迟，立即校验连通性并触发一次刷新
        refresh(notificationConfig, true);
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        try {
            refresh(notificationConfig, false);
            return true;
        } catch (Exception e) {
            log.error("Plex 媒体库刷新失败: {}", e.getMessage(), e);
            return false;
        }
    }

    /**
     * 执行 Plex 媒体库刷新
     *
     * @param notificationConfig 通知配置
     * @param skipDelay          是否跳过延迟等待
     */
    private void refresh(NotificationConfig notificationConfig, boolean skipDelay) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String host = StrUtil.removeSuffix(MapUtil.getStr(params, "host", "").trim(), "/");
        String token = MapUtil.getStr(params, "token", "").trim();
        String libraries = MapUtil.getStr(params, "libraries", "").trim();
        Long delayed = MapUtil.getLong(params, "delayed", 0L);
        boolean force = Boolean.TRUE.equals(MapUtil.getBool(params, "force", false));

        Assert.notBlank(host, "Plex 地址不能为空");
        Assert.notBlank(token, "X-Plex-Token 不能为空");

        if (!skipDelay && Objects.nonNull(delayed) && delayed > 0) {
            ThreadUtil.sleep(delayed, TimeUnit.SECONDS);
        }

        Map<String, String> headers = toHeaderMap(token);
        String query = force ? "?force=1" : "";

        // 未指定媒体库时刷新全部媒体库
        if (StrUtil.isBlank(libraries)) {
            refreshSection(host, "all", "全部媒体库", query, headers);
            return;
        }

        // 解析用户指定的媒体库名称或 Section ID（兼容中英文逗号与换行分隔）
        Set<String> targets = StrUtil.split(libraries.replace('，', ',').replace('\n', ','), ',')
                .stream()
                .map(String::trim)
                .filter(StrUtil::isNotBlank)
                .collect(Collectors.toCollection(LinkedHashSet::new));

        if (CollUtil.isEmpty(targets)) {
            refreshSection(host, "all", "全部媒体库", query, headers);
            return;
        }

        List<PlexSection> sections = getSections(host, headers);
        List<PlexSection> matched = sections.stream()
                .filter(section -> targets.stream().anyMatch(target ->
                        StrUtil.equalsIgnoreCase(target, section.key())
                                || StrUtil.equalsIgnoreCase(target, section.title())))
                .toList();

        if (CollUtil.isEmpty(matched)) {
            String available = sections.stream()
                    .map(s -> s.title() + "(" + s.key() + ")")
                    .collect(Collectors.joining("、"));
            throw new IllegalArgumentException(
                    StrUtil.format("未匹配到指定 Plex 媒体库: {}，当前可用媒体库: {}", libraries,
                            StrUtil.blankToDefault(available, "无"))
            );
        }

        for (PlexSection section : matched) {
            refreshSection(host, section.key(), section.title(), query, headers);
        }
    }

    /**
     * 获取 Plex 全部媒体库（Sections）列表
     */
    private List<PlexSection> getSections(String host, Map<String, String> headers) {
        return HttpReq.get(host + "/library/sections")
                .headerMap(headers, true)
                .thenFunction(res -> {
                    HttpReq.assertStatus(res);
                    JsonObject root = GsonStatic.fromJson(res.body(), JsonObject.class);
                    if (Objects.isNull(root) || !root.has("MediaContainer")) {
                        return List.of();
                    }
                    JsonObject container = root.getAsJsonObject("MediaContainer");
                    if (Objects.isNull(container) || !container.has("Directory")) {
                        return List.of();
                    }
                    JsonArray directories = container.getAsJsonArray("Directory");
                    if (Objects.isNull(directories)) {
                        return List.of();
                    }
                    List<PlexSection> result = new ArrayList<>();
                    for (JsonElement element : directories) {
                        if (Objects.isNull(element) || !element.isJsonObject()) {
                            continue;
                        }
                        JsonObject dir = element.getAsJsonObject();
                        String key = getString(dir, "key");
                        String title = getString(dir, "title");
                        if (StrUtil.isNotBlank(key)) {
                            result.add(new PlexSection(key, StrUtil.blankToDefault(title, key)));
                        }
                    }
                    return result;
                });
    }

    /**
     * 触发单个或全部 Plex 媒体库扫描
     */
    private void refreshSection(String host, String sectionKey, String title, String query, Map<String, String> headers) {
        String url = host + "/library/sections/" + sectionKey + "/refresh" + query;
        HttpReq.get(url)
                .headerMap(headers, true)
                .then(res -> {
                    HttpReq.assertStatus(res);
                    log.info("正在扫描 Plex 媒体库 key: {} name: {}", sectionKey, title);
                });
    }

    /**
     * 构造 Plex API 请求头（要求返回 JSON 并携带认证令牌）
     */
    private Map<String, String> toHeaderMap(String token) {
        return Map.of(
                "X-Plex-Token", token,
                "Accept", "application/json"
        );
    }

    private String getString(JsonObject obj, String member) {
        JsonElement el = obj.get(member);
        if (Objects.isNull(el) || el.isJsonNull()) {
            return "";
        }
        return el.getAsString();
    }

    /**
     * Plex 媒体库简要信息
     */
    private record PlexSection(String key, String title) {
    }
}

package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import ani.rss.util.other.ConfigUtil;
import cn.hutool.core.codec.Base64;
import cn.hutool.core.io.FileUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.File;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * ani-rss-desktop 系统原生通知插件
 */
@Slf4j
@Component
public class DesktopNotification implements BaseNotification {

    private static final String ENV_NOTIFY_URL = "ANI_RSS_DESKTOP_NOTIFY_URL";
    private static final String ENV_NOTIFY_TOKEN = "ANI_RSS_DESKTOP_NOTIFY_TOKEN";
    private static final long MAX_COVER_BYTES = 2 * 1024 * 1024L;

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        sendInternal(notificationConfig, ani, text, notificationStatusEnum, true);
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        try {
            return sendInternal(notificationConfig, ani, text, notificationStatusEnum, false);
        } catch (Exception e) {
            log.error("桌面端系统通知发送失败: {}", e.getMessage());
            return false;
        }
    }

    private boolean sendInternal(NotificationConfig notificationConfig,
                                 Ani ani,
                                 String text,
                                 NotificationStatusEnum notificationStatusEnum,
                                 boolean throwOnError) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String url = StrUtil.blankToDefault(
                MapUtil.getStr(params, "notifyUrl", "").trim(),
                StrUtil.blankToDefault(System.getenv(ENV_NOTIFY_URL), "").trim()
        );
        String token = StrUtil.blankToDefault(
                MapUtil.getStr(params, "token", "").trim(),
                StrUtil.blankToDefault(System.getenv(ENV_NOTIFY_TOKEN), "").trim()
        );

        Assert.notBlank(url, "未检测到 ani-rss-desktop 运行环境，请通过桌面端启动或手动填写回调地址");
        Assert.notBlank(token, "未检测到 ani-rss-desktop 通知鉴权令牌");

        String customTitle = MapUtil.getStr(params, "title", "").trim();
        String defaultTitle = Objects.nonNull(ani) && StrUtil.isNotBlank(ani.getTitle())
                ? ani.getTitle()
                : "ANI-RSS";
        String title = StrUtil.blankToDefault(customTitle, defaultTitle);
        String subtitle = Objects.nonNull(notificationStatusEnum)
                ? StrUtil.blankToDefault(notificationStatusEnum.getAction(), "")
                : "";
        String bodyText = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        boolean silent = Boolean.TRUE.equals(MapUtil.getBool(params, "silent", false));
        String group = StrUtil.blankToDefault(MapUtil.getStr(params, "group", ""), "ani-rss").trim();
        boolean withImage = Boolean.TRUE.equals(MapUtil.getBool(params, "withImage", true));

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("subtitle", subtitle);
        body.put("body", bodyText);
        body.put("silent", silent);
        if (StrUtil.isNotBlank(group)) {
            body.put("group", group);
        }
        if (withImage) {
            String coverBase64 = readLocalCoverBase64(ani);
            if (StrUtil.isNotBlank(coverBase64)) {
                body.put("image", coverBase64);
            }
        }

        return HttpReq.post(url)
                .bearerAuth(token)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    if (res.isOk()) {
                        return true;
                    }
                    String errMsg = extractErrorMessage(res.body(), res.getStatus());
                    if (throwOnError) {
                        throw new IllegalStateException(errMsg);
                    }
                    log.error("桌面端系统通知返回失败: {}", errMsg);
                    return false;
                });
    }

    /**
     * 读取本地 files/ 下已缓存的番剧封面并编码为 Base64，供系统通知作为附件展示
     */
    private String readLocalCoverBase64(Ani ani) {
        if (Objects.isNull(ani) || StrUtil.isBlank(ani.getCover())) {
            return "";
        }
        String cover = ani.getCover().trim();
        if ("cover.png".equalsIgnoreCase(cover)) {
            return "";
        }
        File coverFile = FileUtil.file(ConfigUtil.getConfigDir(), "files", cover);
        if (!FileUtil.isFile(coverFile) || coverFile.length() <= 0 || coverFile.length() > MAX_COVER_BYTES) {
            return "";
        }
        try {
            return Base64.encode(FileUtil.readBytes(coverFile));
        } catch (Exception e) {
            log.debug("读取本地封面失败: {}", e.getMessage());
            return "";
        }
    }

    private String extractErrorMessage(String responseBody, int status) {
        try {
            JsonObject json = GsonStatic.fromJson(responseBody, JsonObject.class);
            if (Objects.nonNull(json) && json.has("message")) {
                JsonElement msg = json.get("message");
                if (Objects.nonNull(msg) && !msg.isJsonNull() && StrUtil.isNotBlank(msg.getAsString())) {
                    return msg.getAsString();
                }
            }
        } catch (Exception ignored) {
        }
        return "桌面端系统通知返回异常状态码: " + status;
    }
}

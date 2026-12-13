package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Discord Webhook 通知插件
 */
@Slf4j
@Component
public class DiscordNotification implements BaseNotification {

    private static final int DEFAULT_EMBED_COLOR = 0x5865F2;

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "Discord 通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String webhook = MapUtil.getStr(params, "webhook", "").trim();
        String username = StrUtil.blankToDefault(MapUtil.getStr(params, "username", ""), "ANI-RSS").trim();
        boolean useEmbed = Boolean.TRUE.equals(MapUtil.getBool(params, "embed", true));
        String title = StrUtil.blankToDefault(MapUtil.getStr(params, "title", ""), "ANI-RSS 通知").trim();
        String colorHex = MapUtil.getStr(params, "color", "#5865F2").trim();
        boolean withImage = Boolean.TRUE.equals(MapUtil.getBool(params, "withImage", true));

        Assert.notBlank(webhook, "Discord Webhook 地址不能为空");

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum);
        Map<String, Object> body = new LinkedHashMap<>();
        if (StrUtil.isNotBlank(username)) {
            body.put("username", username);
        }

        if (useEmbed) {
            Map<String, Object> embed = new LinkedHashMap<>();
            if (StrUtil.isNotBlank(title)) {
                embed.put("title", title);
            }
            embed.put("description", content);
            embed.put("color", parseHexColor(colorHex));

            if (withImage && Objects.nonNull(ani)) {
                String image = StrUtil.blankToDefault(ani.getImage(), "");
                if (StrUtil.startWithAnyIgnoreCase(image, "http://", "https://")) {
                    embed.put("thumbnail", Map.of("url", image));
                }
            }
            body.put("embeds", List.of(embed));
        } else {
            String message = StrUtil.isNotBlank(title) ? "**" + title + "**\n" + content : content;
            body.put("content", message);
        }

        return HttpReq.post(webhook)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    // Discord Webhook 成功通常返回 204 No Content 或 200 OK
                    boolean ok = res.isOk();
                    if (!ok) {
                        log.error("Discord 通知返回失败 status: {} body: {}", res.getStatus(), res.body());
                    }
                    return ok;
                });
    }

    private int parseHexColor(String hex) {
        if (StrUtil.isBlank(hex)) {
            return DEFAULT_EMBED_COLOR;
        }
        String clean = StrUtil.removePrefix(hex.trim(), "#");
        try {
            return Integer.parseInt(clean, 16) & 0xFFFFFF;
        } catch (NumberFormatException e) {
            return DEFAULT_EMBED_COLOR;
        }
    }
}

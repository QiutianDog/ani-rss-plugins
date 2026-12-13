package ani.rss.notification;

import ani.rss.commons.GsonStatic;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.util.basic.HttpReq;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.ReUtil;
import cn.hutool.core.util.StrUtil;
import com.google.gson.JsonObject;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Server酱 Max（ServerChan Max）通知插件
 */
@Slf4j
@Component
public class ServerChanMaxNotification implements BaseNotification {

    private static final String SEND_KEY_UID_REGEX = "^scx-(\\d+)-.+$";

    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Boolean ok = send(notificationConfig, ani, text, notificationStatusEnum);
        Assert.isTrue(Boolean.TRUE.equals(ok), "ServerChan Max 通知发送失败");
    }

    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String sendKey = MapUtil.getStr(params, "sendKey", "").trim();
        String customApiUrl = MapUtil.getStr(params, "apiUrl", "").trim();
        String customTitle = MapUtil.getStr(params, "title", "").trim();
        String tagsStr = MapUtil.getStr(params, "tags", "ani-rss").trim();
        boolean withImage = Boolean.TRUE.equals(MapUtil.getBool(params, "withImage", true));

        Assert.notBlank(sendKey, "ServerChan Max SendKey 不能为空");

        String url = resolveApiUrl(sendKey, customApiUrl);

        String defaultTitle = Objects.nonNull(ani) && StrUtil.isNotBlank(ani.getTitle())
                ? ani.getTitle()
                : "ANI-RSS 通知";
        String title = StrUtil.blankToDefault(customTitle, defaultTitle);

        String content = replaceNotificationTemplate(ani, notificationConfig, text, notificationStatusEnum)
                .replace("\n", "\n\n");
        if (withImage && Objects.nonNull(ani)) {
            String image = StrUtil.blankToDefault(ani.getImage(), "");
            if (StrUtil.startWithAnyIgnoreCase(image, "http://", "https://")) {
                content = content + "\n\n![cover](" + image + ")";
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("title", title);
        body.put("desp", content);

        if (StrUtil.isNotBlank(tagsStr)) {
            List<String> tags = StrUtil.split(tagsStr.replace('，', ',').replace('|', ','), ',')
                    .stream()
                    .map(String::trim)
                    .filter(StrUtil::isNotBlank)
                    .toList();
            if (CollUtil.isNotEmpty(tags)) {
                body.put("tags", tags);
            }
        }

        return HttpReq.post(url)
                .bearerAuth(sendKey)
                .body(GsonStatic.toJson(body))
                .thenFunction(res -> {
                    HttpReq.assertStatus(res);
                    JsonObject json = GsonStatic.fromJson(res.body(), JsonObject.class);
                    boolean success = Objects.nonNull(json)
                            && json.has("code")
                            && json.get("code").getAsInt() == 0;
                    if (!success) {
                        log.error("ServerChan Max 通知返回失败: {}", res.body());
                    }
                    return success;
                });
    }

    /**
     * 优先使用自定义接口地址；留空时从 scx-<uid>-<token> 中提取 uid 拼装官方端点
     */
    private String resolveApiUrl(String sendKey, String customApiUrl) {
        if (StrUtil.isNotBlank(customApiUrl)) {
            return customApiUrl;
        }
        String uid = ReUtil.get(SEND_KEY_UID_REGEX, sendKey, 1);
        Assert.notBlank(uid, "SendKey 格式不正确，应为 scx-<uid>-<token>");
        return StrUtil.format("https://{}.max.ft07.com/v1/send", uid);
    }
}

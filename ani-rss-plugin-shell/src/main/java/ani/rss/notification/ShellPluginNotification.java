package ani.rss.notification;

import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.system.SystemUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

/**
 * 通过通知触发本地命令，并限制进程运行时间。
 */
@Slf4j
@Component
public class ShellPluginNotification implements BaseNotification {

    /**
     * 测试
     *
     * @param notificationConfig     通知配置
     * @param ani                    订阅
     * @param text                   通知内容
     * @param notificationStatusEnum 通知状态
     */
    @Override
    public void test(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        send(notificationConfig, ani, text, notificationStatusEnum);
    }

    /**
     * 发送通知
     *
     * @param notificationConfig     通知配置
     * @param ani                    订阅
     * @param text                   通知内容
     * @param notificationStatusEnum 通知状态
     * @return 是否成功
     */
    @Override
    public Boolean send(NotificationConfig notificationConfig, Ani ani, String text, NotificationStatusEnum notificationStatusEnum) {
        Map<String, Object> params = notificationConfig.getPluginParams();
        String shell = MapUtil.getStr(params, "shellCommand", "");
        int timeoutSeconds = MapUtil.getInt(params, "shellTimeoutSeconds", 10);
        Assert.notBlank(shell, "shell 不能为空");
        Assert.isTrue(timeoutSeconds > 0, "存活限制必须大于 0");

        // 使用临时模板保留备注变量，避免覆盖已保存的通知模板。
        NotificationConfig commandTemplate = new NotificationConfig()
                .setComment(notificationConfig.getComment())
                .setNotificationTemplate(shell);
        shell = replaceNotificationTemplate(ani, commandTemplate, text, notificationStatusEnum);

        log.debug(shell);

        Process process = null;
        try {
            process = new ProcessBuilder(getShellCommand(shell))
                    .redirectErrorStream(true)
                    .start();
            long pid = process.pid();
            log.info("pid: {}", pid);

            CompletableFuture<String> outputFuture = readStreamAsync(process.getInputStream());

            process.onExit()
                    .thenAccept(result -> {
                        try {
                            String output = outputFuture.get(5, TimeUnit.SECONDS);
                            log.debug(output);
                        } catch (Exception ignored) {
                        }

                        int exitValue = result.exitValue();
                        log.info("已退出 pid: {}, exit: {}", pid, exitValue);
                    });

            try {
                boolean b = process.waitFor(timeoutSeconds, TimeUnit.SECONDS);
                if (!b) {
                    log.info("存活超时已强制停止 pid: {}", pid);
                    process.destroy();
                    return false;
                }
            } catch (InterruptedException e) {
                log.error(e.getMessage(), e);
                return false;
            }
            return process.exitValue() == 0;
        } catch (Exception e) {
            throw new RuntimeException(e);
        } finally {
            if (Objects.nonNull(process)) {
                process.destroy();
            }
        }
    }

    /** 按运行平台选择命令解释器。 */
    private static String[] getShellCommand(String fullCommand) {
        boolean isWindows = SystemUtil.getOsInfo().isWindows();
        return isWindows ?
                new String[]{"cmd.exe", "/c", fullCommand} :
                new String[]{"sh", "-c", fullCommand};
    }

    /** 异步消费进程输出，避免输出缓冲区占满后阻塞进程。 */
    private static CompletableFuture<String> readStreamAsync(InputStream input) {
        return CompletableFuture.supplyAsync(() -> {
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(input, StandardCharsets.UTF_8))) {
                return reader.lines().collect(Collectors.joining("\n"));
            } catch (IOException e) {
                throw new CompletionException("流读取异常", e);
            }
        });
    }

}

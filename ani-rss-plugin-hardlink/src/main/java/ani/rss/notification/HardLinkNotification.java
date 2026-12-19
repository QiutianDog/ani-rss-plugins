package ani.rss.notification;

import ani.rss.commons.FileUtils;
import ani.rss.entity.Ani;
import ani.rss.entity.NotificationConfig;
import ani.rss.enums.NotificationStatusEnum;
import ani.rss.service.DownloadService;
import cn.hutool.core.lang.Assert;
import cn.hutool.core.map.MapUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.extra.spring.SpringUtil;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.FileAlreadyExistsException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;

import static java.nio.file.LinkOption.NOFOLLOW_LINKS;

/**
 * 下载完成后将视频和字幕硬链接到媒体库。
 */
@Slf4j
@Component
public class HardLinkNotification implements BaseNotification {
    private static final String TARGET_PATH = "hardLinkTargetPath";
    private static final String OVA_TARGET_PATH = "hardLinkOvaTargetPath";

    /**
     * 测试通知时校验触发状态和目标路径配置。
     */
    @Override
    public void test(NotificationConfig config, Ani ani, String text, NotificationStatusEnum status) {
        List<NotificationStatusEnum> statuses = config.getStatusList();
        Assert.isTrue(statuses != null && statuses.contains(NotificationStatusEnum.DOWNLOAD_END), "请勾选下载完成");
        Map<String, Object> params = config.getPluginParams();
        String target = MapUtil.getStr(params, TARGET_PATH, "");
        String ovaTarget = MapUtil.getStr(params, OVA_TARGET_PATH, "");
        Assert.isTrue(StrUtil.isNotBlank(target) || StrUtil.isNotBlank(ovaTarget), "请填写至少一个入库位置");
    }

    /**
     * 在下载完成后按订阅类型选择目标路径，创建尚缺的硬链接。
     */
    @Override
    public Boolean send(NotificationConfig config, Ani ani, String text, NotificationStatusEnum status) {
        if (status != NotificationStatusEnum.DOWNLOAD_END) {
            return true;
        }

        boolean ova = Boolean.TRUE.equals(ani.getOva());
        String template = MapUtil.getStr(config.getPluginParams(), ova ? OVA_TARGET_PATH : TARGET_PATH, "");
        if (StrUtil.isBlank(template)) {
            log.debug("未配置{}硬链接入库位置，跳过 {}", ova ? "OVA / 剧场版" : "番剧", ani.getTitle());
            return true;
        }

        DownloadService downloadService = SpringUtil.getBean(DownloadService.class);
        String downloadPath = downloadService.getDownloadPath(ani);
        Assert.notBlank(downloadPath, "订阅下载路径为空");
        Path source = Path.of(downloadPath).toAbsolutePath().normalize();
        Path target = Path.of(downloadService.getDownloadPath(ani, template)).toAbsolutePath().normalize();

        try {
            List<Path> files;
            try (Stream<Path> entries = Files.list(source)) {
                files = entries
                        .filter(path -> Files.isRegularFile(path, NOFOLLOW_LINKS))
                        .filter(this::isMediaFile)
                        .toList();
            }
            if (files.isEmpty()) {
                log.debug("未找到可硬链接入库的文件 {}", source);
                return true;
            }

            Files.createDirectories(target);
            for (Path file : files) {
                createHardLink(file, target.resolve(file.getFileName()));
            }
            return true;
        } catch (IOException e) {
            throw new UncheckedIOException("硬链接入库失败 " + source + " → " + target + "。请确认路径可访问且位于支持硬链接的同一挂载内，" + e.getMessage(), e);
        }
    }

    /**
     * 按文件扩展名识别视频和字幕。
     */
    private boolean isMediaFile(Path path) {
        String name = path.getFileName().toString();
        return FileUtils.isVideoFormat(name) || FileUtils.isSubtitleFormat(name);
    }

    /**
     * 原子创建目标目录项，重复通知和同名冲突都保留现有文件。
     */
    private void createHardLink(Path source, Path target) throws IOException {
        try {
            Files.createLink(target, source);
            log.info("硬链接入库 {} → {}", source, target);
        } catch (FileAlreadyExistsException e) {
            // 同一个文件表示已经入库，同名的其他文件交由用户处理。
            if (!Files.isRegularFile(target, NOFOLLOW_LINKS) || !Files.isSameFile(source, target)) {
                log.warn("硬链接入库跳过同名目标 {} → {}", source, target);
            }
        }
    }
}

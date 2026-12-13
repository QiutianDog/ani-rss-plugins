package ani.rss.entity.gopeed;

import ani.rss.commons.FileUtils;
import ani.rss.entity.torrent.TorrentsInfo;
import ani.rss.enums.TorrentsStateEnum;
import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.ObjectUtil;
import cn.hutool.core.util.StrUtil;
import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.util.Collections;
import java.util.List;
import java.util.Objects;

/**
 * Gopeed 下载任务实体（GET /api/v1/tasks）
 */
@Data
@Accessors(chain = true)
public class GopeedTask implements Serializable {

    /**
     * 任务 ID
     */
    private String id;

    /**
     * 协议类型（如 http / bt）
     */
    private String protocol;

    /**
     * 任务名称
     */
    private String name;

    /**
     * 任务元数据
     */
    private Meta meta;

    /**
     * 任务状态（ready / running / pause / wait / error / done）
     */
    private String status;

    /**
     * 是否正在做种上传
     */
    private Boolean uploading;

    /**
     * 进度信息
     */
    private Progress progress;

    /**
     * 总大小（bytes）
     */
    private Long size;

    /**
     * 创建时间
     */
    private String createdAt;

    /**
     * 更新时间
     */
    private String updatedAt;

    @Data
    @Accessors(chain = true)
    public static class Meta implements Serializable {
        private GopeedCreateTaskReq.Request req;
        private GopeedCreateTaskReq.Options opts;
        private Resource res;
    }

    @Data
    @Accessors(chain = true)
    public static class Resource implements Serializable {
        /**
         * 资源名称
         */
        private String name;

        /**
         * 资源总大小（bytes）
         */
        private Long size;

        /**
         * 是否支持断点续传
         */
        private Boolean range;

        /**
         * 文件列表
         */
        private List<FileInfo> files;

        /**
         * 资源哈希（BT 任务为 infoHash）
         */
        private String hash;
    }

    @Data
    @Accessors(chain = true)
    public static class FileInfo implements Serializable {
        /**
         * 文件名
         */
        private String name;

        /**
         * 相对路径
         */
        private String path;

        /**
         * 文件大小（bytes）
         */
        private Long size;
    }

    @Data
    @Accessors(chain = true)
    public static class Progress implements Serializable {
        /**
         * 已耗时（ns）
         */
        private Long used;

        /**
         * 当前下载速度（bytes/s）
         */
        private Long speed;

        /**
         * 已下载大小（bytes）
         */
        private Long downloaded;

        /**
         * 当前上传速度（bytes/s）
         */
        private Long uploadSpeed;

        /**
         * 已上传大小（bytes）
         */
        private Long uploaded;
    }

    /**
     * 转换为 ani-rss 统一的 TorrentsInfo
     */
    public TorrentsInfo toTorrentsInfo() {
        Resource res = Objects.nonNull(meta) ? meta.getRes() : null;
        GopeedCreateTaskReq.Options opts = Objects.nonNull(meta) ? meta.getOpts() : null;

        String taskName = StrUtil.blankToDefault(name, Objects.nonNull(res) ? res.getName() : "");
        String savePath = Objects.nonNull(opts) ? FileUtils.getAbsolutePath(opts.getPath()) : "";
        String hash = Objects.nonNull(res) && StrUtil.isNotBlank(res.getHash()) ? res.getHash() : id;

        long totalSize = ObjectUtil.defaultIfNull(
                Objects.nonNull(res) && Objects.nonNull(res.getSize()) ? res.getSize() : size,
                0L
        );
        long downloaded = Objects.nonNull(progress) ? ObjectUtil.defaultIfNull(progress.getDownloaded(), 0L) : 0L;

        List<String> files = Objects.nonNull(res) && CollUtil.isNotEmpty(res.getFiles())
                ? res.getFiles().stream()
                .map(FileInfo::getName)
                .filter(StrUtil::isNotBlank)
                .toList()
                : Collections.emptyList();

        return new TorrentsInfo()
                .setId(id)
                .setHash(hash)
                .setName(taskName)
                .setSavePath(savePath)
                .setTagList(Collections.emptyList())
                .setState(toTorrentsStateEnum())
                .setFilesSupplier(() -> files)
                .progress(downloaded, totalSize);
    }

    /**
     * 映射 Gopeed 任务状态到 ani-rss 状态枚举
     */
    private TorrentsStateEnum toTorrentsStateEnum() {
        if (StrUtil.isBlank(status)) {
            return TorrentsStateEnum.unknown;
        }
        return switch (status.toLowerCase()) {
            case "done", "completed" -> Boolean.TRUE.equals(uploading)
                    ? TorrentsStateEnum.uploading
                    : TorrentsStateEnum.stoppedUP;
            case "running" -> TorrentsStateEnum.downloading;
            case "pause", "paused" -> TorrentsStateEnum.stoppedDL;
            case "ready", "wait", "waiting" -> TorrentsStateEnum.queuedDL;
            case "error", "failed" -> TorrentsStateEnum.error;
            default -> TorrentsStateEnum.unknown;
        };
    }
}

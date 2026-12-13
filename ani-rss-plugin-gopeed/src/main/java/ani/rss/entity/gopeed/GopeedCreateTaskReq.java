package ani.rss.entity.gopeed;

import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.util.List;
import java.util.Map;

/**
 * Gopeed 创建下载任务请求体（POST /api/v1/tasks）
 */
@Data
@Accessors(chain = true)
public class GopeedCreateTaskReq implements Serializable {

    /**
     * 下载资源请求参数
     */
    private Request req;

    /**
     * 下载选项
     */
    private Options opts;

    @Data
    @Accessors(chain = true)
    public static class Request implements Serializable {
        /**
         * 下载链接（支持 HTTP/HTTPS/Magnet 等）
         */
        private String url;

        /**
         * 扩展参数
         */
        private Map<String, Object> extra;

        /**
         * 自定义标签
         */
        private Map<String, String> labels;
    }

    @Data
    @Accessors(chain = true)
    public static class Options implements Serializable {
        /**
         * 保存文件名
         */
        private String name;

        /**
         * 保存目录路径
         */
        private String path;

        /**
         * 选择下载的文件索引列表
         */
        private List<Integer> selectFiles;

        /**
         * 扩展参数
         */
        private Map<String, Object> extra;
    }
}

package ani.rss.entity.gopeed;

import lombok.Data;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.util.Objects;

/**
 * Gopeed REST API 通用响应包装
 *
 * @param <T> 响应数据类型
 */
@Data
@Accessors(chain = true)
public class GopeedResult<T> implements Serializable {

    /**
     * 状态码（0 表示成功）
     */
    private Integer code;

    /**
     * 提示或错误信息
     */
    private String msg;

    /**
     * 响应数据
     */
    private T data;

    public boolean isOk() {
        return Objects.equals(0, code);
    }
}

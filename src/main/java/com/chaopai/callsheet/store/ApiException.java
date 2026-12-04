package com.chaopai.callsheet.store;

import java.util.List;

/** 业务规则/校验异常，由全局处理器转成 4xx JSON。 */
public class ApiException extends RuntimeException {
    public final int status;
    public final List<String> violations;

    public ApiException(int status, String message, List<String> violations) {
        super(message);
        this.status = status;
        this.violations = violations;
    }
}

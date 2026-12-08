package com.pms.dto.request;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * 注册请求。
 *
 * <p>本系统以手机号作为登录账号（对应课程模板里的"学号"），
 * 长度 7~12 位纯数字，兼容 11 位手机号。
 */
public record RegisterRequest(

        @NotBlank(message = "不能为空")
        @Pattern(regexp = "^\\d{7,12}$", message = "必须是 7~12 位数字")
        String phone,

        @NotBlank(message = "不能为空")
        @Size(min = 2, max = 20, message = "长度必须在 2~20 之间")
        String realName,

        @NotBlank(message = "不能为空")
        @Pattern(regexp = "^(?=.*[A-Za-z])(?=.*\\d).{8,}$",
                message = "至少 8 位，且同时包含字母和数字")
        String password
) {
}

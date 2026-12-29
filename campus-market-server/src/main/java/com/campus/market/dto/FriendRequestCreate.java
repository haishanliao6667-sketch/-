package com.campus.market.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 发起好友申请。
 */
@Data
public class FriendRequestCreate {

    @NotNull(message = "请选择要添加的同学")
    private Long toUserId;

    /** 附言，说明来意（如「同班」「想要你那本书」） */
    @Size(max = 128, message = "附言不超过 128 字")
    private String message;
}

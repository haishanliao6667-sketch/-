package com.campus.market.dto;

import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * 修改好友备注与分组。
 */
@Data
public class FriendUpdateRequest {

    /** 备注名，留空表示不修改 */
    @Size(max = 32, message = "备注名不超过 32 字")
    private String remark;

    /** 分组：同学 / 同乡 / 社团 等；留空表示不修改 */
    @Size(max = 32, message = "分组名不超过 32 字")
    private String groupName;
}

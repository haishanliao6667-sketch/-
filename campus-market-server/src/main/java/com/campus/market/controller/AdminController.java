package com.campus.market.controller;

import com.campus.market.common.PageResult;
import com.campus.market.common.Result;
import com.campus.market.dto.ReportHandleRequest;
import com.campus.market.dto.UserSanctionRequest;
import com.campus.market.dto.VerifyAuditRequest;
import com.campus.market.dto.WordSaveRequest;
import com.campus.market.entity.AuditLog;
import com.campus.market.service.AdminService;
import com.campus.market.service.ReportService;
import com.campus.market.vo.AdminUserVO;
import com.campus.market.vo.AuditContentVO;
import com.campus.market.vo.DashboardVO;
import com.campus.market.vo.ReportVO;
import com.campus.market.vo.VerifyApplyVO;
import com.campus.market.vo.WordVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 管理后台。当前只开了「学号认证审核」这一块，其余（举报、词库、看板）后续补齐。
 *
 * <p>路径前缀 {@code /api/v1/admin/**} 已在 {@code SecurityConfig} 里限制为
 * 管理员角色可访问；通过/驳回两个写操作再收紧到 {@code ROLE_ADMIN}，
 * 客服（SUPPORT）与版主（MODERATOR）只能看待审列表，不能直接批认证。</p>
 */
@Tag(name = "09 管理后台", description = "学号认证审核队列（M10 第一块）")
@RestController
@RequestMapping("/api/v1/admin")
@RequiredArgsConstructor
public class AdminController {

    private final AdminService adminService;
    private final ReportService reportService;

    @Operation(summary = "待审核认证申请列表", description = "按提交先后排序；管理员/版主/客服均可查看")
    @GetMapping("/verifications")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR', 'SUPPORT')")
    public Result<PageResult<VerifyApplyVO>> pending(
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(adminService.pendingVerifications(page, size));
    }

    @Operation(summary = "认证通过", description = "仅超级管理员；通过后申请人立刻可以发布与交易")
    @PostMapping("/verifications/{userId}/approve")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> approve(@PathVariable Long userId,
                                @RequestBody(required = false) VerifyAuditRequest req) {
        adminService.approve(userId, req == null ? null : req.getRemark());
        return Result.ok("已通过认证", null);
    }

    @Operation(summary = "认证驳回", description = "仅超级管理员；必须填原因，原因会下发给申请人")
    @PostMapping("/verifications/{userId}/reject")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> reject(@PathVariable Long userId,
                               @RequestBody(required = false) VerifyAuditRequest req) {
        adminService.reject(userId, req == null ? null : req.getRemark());
        return Result.ok("已驳回", null);
    }

    /* ---------------- 内容审核队列（M10-02） ---------------- */

    @Operation(summary = "待人工复核内容列表",
            description = "type=post 动态（默认）/ item 商品；列 review_status=1 的内容；"
                    + "先发后审时已发布内容也会进入队列")
    @GetMapping("/contents")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR', 'SUPPORT')")
    public Result<PageResult<AuditContentVO>> contents(
            @RequestParam(required = false, defaultValue = "post") String type,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(adminService.pendingContents(type, page, size));
    }

    @Operation(summary = "复核通过",
            description = "先审后发的待审内容转为正常/在售；先发后审的已发布内容保持原业务状态，并通知作者")
    @PostMapping("/contents/{type}/{id}/approve")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public Result<Void> approveContent(@PathVariable String type, @PathVariable Long id) {
        adminService.approveContent(type, id);
        return Result.ok("已通过", null);
    }

    @Operation(summary = "复核驳回", description = "动态「下架」、商品「违规下架」，原因通知作者")
    @PostMapping("/contents/{type}/{id}/reject")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public Result<Void> rejectContent(@PathVariable String type,
                                      @PathVariable Long id,
                                      @RequestBody(required = false) VerifyAuditRequest req) {
        adminService.rejectContent(type, id, req == null ? null : req.getRemark());
        return Result.ok("已驳回", null);
    }

    /* ---------------- 举报处理（M10-03） ---------------- */

    @Operation(summary = "举报队列",
            description = "status：0待处理 / 1已处理 / 2已驳回，缺省为全部；待处理的排在前面")
    @GetMapping("/reports")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR', 'SUPPORT')")
    public Result<PageResult<ReportVO>> reports(
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer targetType,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(reportService.adminList(status, targetType, page, size));
    }

    @Operation(summary = "处置举报",
            description = "action：IGNORE 驳回 / OFFLINE 下架内容 / MUTE 禁言作者 / BAN 封禁作者；"
                    + "处置结果会推送给举报人")
    @PostMapping("/reports/{id}/handle")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public Result<Void> handleReport(@PathVariable Long id,
                                     @Valid @RequestBody ReportHandleRequest req) {
        reportService.handle(id, req);
        return Result.ok("已处置", null);
    }

    /* ---------------- 用户管理（M10-01） ---------------- */

    @Operation(summary = "用户列表", description = "keyword 可搜昵称/手机号/学号/真实姓名")
    @GetMapping("/users")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR', 'SUPPORT')")
    public Result<PageResult<AdminUserVO>> users(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer status,
            @RequestParam(required = false) Integer verifyStatus,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "10") long size) {
        return Result.ok(adminService.users(keyword, status, verifyStatus, page, size));
    }

    @Operation(summary = "禁言 / 封禁 / 解除", description = "action：MUTE / BAN / UNBAN；days 缺省 7 天")
    @PostMapping("/users/{id}/sanction")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> sanction(@PathVariable Long id,
                                 @Valid @RequestBody UserSanctionRequest req) {
        adminService.sanction(id, req);
        return Result.ok("已执行", null);
    }

    /* ---------------- 敏感词库（M10-06） ---------------- */

    @Operation(summary = "词库列表", description = "level：1提醒 / 2复审 / 3拦截；带累计命中次数")
    @GetMapping("/words")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public Result<PageResult<WordVO>> words(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) Integer level,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(adminService.words(keyword, level, page, size));
    }

    @Operation(summary = "新增或修改词条",
            description = "带 id 为修改、不带为新增；保存后会立即重建敏感词 Trie，无需重启")
    @PostMapping("/words")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR')")
    public Result<Long> saveWord(@Valid @RequestBody WordSaveRequest req) {
        return Result.ok("已保存", adminService.saveWord(req));
    }

    @Operation(summary = "删除词条")
    @DeleteMapping("/words/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<Void> deleteWord(@PathVariable Long id) {
        adminService.deleteWord(id);
        return Result.ok("已删除", null);
    }

    /* ---------------- 看板与审计（M10-08 / M10-11） ---------------- */

    @Operation(summary = "数据看板", description = "用户、内容、交易、治理四类指标实时统计")
    @GetMapping("/dashboard")
    @PreAuthorize("hasAnyRole('ADMIN', 'MODERATOR', 'SUPPORT')")
    public Result<DashboardVO> dashboard() {
        return Result.ok(adminService.dashboard());
    }

    @Operation(summary = "操作审计日志", description = "按动作过滤，如 VERIFY_APPROVE / REPORT_HANDLE / WORD_UPDATE")
    @GetMapping("/audit-logs")
    @PreAuthorize("hasRole('ADMIN')")
    public Result<PageResult<AuditLog>> auditLogs(
            @RequestParam(required = false) String action,
            @RequestParam(defaultValue = "1") long page,
            @RequestParam(defaultValue = "20") long size) {
        return Result.ok(adminService.auditLogs(action, page, size));
    }
}

package com.campus.market.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.campus.market.common.BizException;
import com.campus.market.common.ResultCode;
import com.campus.market.common.UserContext;
import com.campus.market.entity.File;
import com.campus.market.mapper.FileMapper;
import com.campus.market.vo.UploadVO;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.StringUtils;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;
import org.springframework.web.multipart.MultipartFile;

import jakarta.servlet.http.HttpServletRequest;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/**
 * 图片上传（M11 的第一块）。
 *
 * <p>课程阶段用本地磁盘存储：文件落在 {@code campus.upload.local-dir} 下按日期分目录，
 * 数据库 {@code t_file} 记一笔，访问走 {@code /uploads/**} 静态映射。
 * 换成 MinIO / OSS 时只要改这个类，接口和表都不用动。</p>
 *
 * <h3>三道闸</h3>
 * <ol>
 *   <li><b>类型</b>：只收 jpeg / png / webp，挡掉上传可执行文件的路子；</li>
 *   <li><b>大小</b>：单图默认 300KB —— 这是「客户端先压缩再上传」约定下的上限；</li>
 *   <li><b>配额</b>：每人每天默认 50 张，防止有人把图床当网盘用。</li>
 * </ol>
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UploadService {

    private static final DateTimeFormatter DIR_FORMATTER = DateTimeFormatter.ofPattern("yyyy/MM/dd");

    /** 扩展名白名单，与 allowed-mime 一一对应 */
    private static final List<String> ALLOWED_EXT = List.of("jpg", "jpeg", "png", "webp");

    private final FileMapper fileMapper;

    @Value("${campus.upload.local-dir:./uploads}")
    private String localDir;

    @Value("${campus.upload.public-base:http://127.0.0.1:8090}")
    private String publicBase;

    @Value("${campus.upload.max-size-kb:300}")
    private int maxSizeKb;

    @Value("${campus.upload.daily-quota:50}")
    private int dailyQuota;

    @Value("${campus.upload.allowed-mime:image/jpeg,image/png,image/webp}")
    private String allowedMime;

    @Transactional
    public UploadVO store(MultipartFile file) {
        Long userId = UserContext.requireUserId();
        if (file == null || file.isEmpty()) {
            throw new BizException(ResultCode.PARAM_ERROR, "请选择要上传的图片");
        }

        String mime = file.getContentType() == null ? "" : file.getContentType().toLowerCase();
        List<String> allowed = Arrays.stream(allowedMime.split(","))
                .map(String::trim).map(String::toLowerCase).toList();
        if (!allowed.contains(mime)) {
            throw new BizException(ResultCode.FILE_TYPE_NOT_ALLOWED,
                    "只支持 " + String.join(" / ", allowed));
        }

        long maxBytes = (long) maxSizeKb * 1024;
        if (file.getSize() > maxBytes) {
            throw new BizException(ResultCode.FILE_TOO_LARGE,
                    "单张图片不能超过 " + maxSizeKb + "KB，请在客户端压缩后再传");
        }

        assertQuota(userId);

        String ext = extension(mime, file.getOriginalFilename());
        String relative = LocalDate.now().format(DIR_FORMATTER) + "/"
                + UUID.randomUUID().toString().replace("-", "") + "." + ext;
        Path target = Paths.get(localDir).toAbsolutePath().normalize().resolve(relative);

        try {
            Files.createDirectories(target.getParent());
            try (InputStream in = file.getInputStream()) {
                Files.copy(in, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException e) {
            log.error("图片写入失败：{}", target, e);
            throw new BizException(ResultCode.SYSTEM_ERROR, "图片保存失败，请稍后重试");
        }

        int width = 0;
        int height = 0;
        try {
            BufferedImage image = ImageIO.read(target.toFile());
            if (image != null) {
                width = image.getWidth();
                height = image.getHeight();
            }
        } catch (Exception e) {
            // 读不出尺寸不影响上传，宽高留 0
            log.debug("图片尺寸解析失败：{}", target);
        }

        String path = "/uploads/" + relative;
        String base = resolvePublicBase();
        File record = new File();
        record.setUserId(userId);
        record.setPath(path);
        // 库里只存相对路径，绝不存 http://host:port —— 换了 IP / 域名之后
        // 老数据的绝对地址会全部失效（手机、后台都会显示破图）。
        record.setUrl(path);
        record.setThumbUrl(path);
        record.setSizeByte((int) file.getSize());
        record.setWidth(width);
        record.setHeight(height);
        record.setMime(mime);
        record.setRefCount(0);
        fileMapper.insert(record);

        UploadVO vo = new UploadVO();
        vo.setId(record.getId());
        vo.setPath(path);
        // 返回给客户端两个都带：path 用于入库（跨机器可用），url 用于立刻显示
        vo.setUrl(base + path);
        vo.setThumbUrl(base + path);
        vo.setSizeByte(record.getSizeByte());
        vo.setWidth(width);
        vo.setHeight(height);
        vo.setMime(mime);

        log.info("用户 {} 上传图片 {}（{}KB，{}x{}）", userId, path, file.getSize() / 1024, width, height);
        return vo;
    }

    /** 当日已传张数 */
    public long todayCount(Long userId) {
        Long count = fileMapper.selectCount(Wrappers.<File>lambdaQuery()
                .eq(File::getUserId, userId)
                .ge(File::getCreatedAt, LocalDate.now().atStartOfDay()));
        return count == null ? 0 : count;
    }

    /**
     * 解析图片地址前缀。
     *
     * <p>{@code campus.upload.public-base=auto}（默认）时，按<b>本次请求的 Host</b> 拼：</p>
     * <ul>
     *   <li>开发者工具里用 127.0.0.1 访问 → 存下来的图片地址就是 127.0.0.1；</li>
     *   <li>手机用局域网 IP 访问 → 存下来的就是局域网 IP。</li>
     * </ul>
     * <p>这样换 WiFi、换 IP 都不用改配置——这是「真机预览」最容易踩的坑，
     * 之前写死前缀时手机上图片全是破图。</p>
     */
    private String resolvePublicBase() {
        if (StringUtils.hasText(publicBase) && !"auto".equalsIgnoreCase(publicBase.trim())) {
            return publicBase.trim();
        }
        try {
            ServletRequestAttributes attributes =
                    (ServletRequestAttributes) RequestContextHolder.getRequestAttributes();
            if (attributes != null) {
                HttpServletRequest request = attributes.getRequest();
                String host = request.getHeader("X-Forwarded-Host");
                if (!StringUtils.hasText(host)) {
                    host = request.getHeader("Host");
                }
                if (StringUtils.hasText(host)) {
                    return request.getScheme() + "://" + host;
                }
            }
        } catch (Exception e) {
            log.debug("解析请求 Host 失败，回退默认前缀", e);
        }
        return "http://127.0.0.1:8090";
    }

    private void assertQuota(Long userId) {
        long used = todayCount(userId);
        if (used >= dailyQuota) {
            throw new BizException(ResultCode.TOO_MANY_REQUESTS,
                    "今天已上传 " + used + " 张，达到每日 " + dailyQuota + " 张上限");
        }
    }

    private String extension(String mime, String originalName) {
        String fromName = "";
        if (originalName != null && originalName.contains(".")) {
            fromName = originalName.substring(originalName.lastIndexOf('.') + 1).toLowerCase();
        }
        if (ALLOWED_EXT.contains(fromName)) {
            return "jpeg".equals(fromName) ? "jpg" : fromName;
        }
        return switch (mime) {
            case "image/png" -> "png";
            case "image/webp" -> "webp";
            default -> "jpg";
        };
    }
}

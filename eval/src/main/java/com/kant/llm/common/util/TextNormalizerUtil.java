package com.kant.llm.common.util;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.text.Normalizer;
import java.util.Locale;

/**
 * L1 指纹链路统一的文本归一化与指纹计算工具。
 *
 * <p>存在意义：指纹入库（离线）与 L1 判定（在线）必须使用<b>同一套</b>归一化与摘要算法，
 * 否则同一份文本在两侧算出不同 Hash，指纹永远无法命中。此前正/负向 Service 各自持有
 * 一份私有实现，在线侧甚至没有计算入口，故收敛到本类作为唯一实现。</p>
 *
 * <p>当前算法（保持与存量指纹数据一致，不可随意变更）：
 * <ol>
 *     <li>Unicode NFKC 规范化：折叠全角/半角、兼容字符；</li>
 *     <li>英文统一小写（固定 {@link Locale#ROOT}，避免土耳其语等区域的大小写陷阱）；</li>
 *     <li>空白折叠：连续空白折叠为单个空格，首尾空白丢弃；</li>
 *     <li>剔除 FORMAT 类字符（零宽字符、BOM、双向控制符）与 ISO 控制字符。</li>
 * </ol>
 * </p>
 *
 * <p>注意：本类<b>不去除标点</b>。标点策略、归一化规则版本化（norm_version）属于后续独立演进项；
 * 一旦变更算法，必须同步重算全部存量指纹，否则新旧 Hash 混用会导致静默失配。</p>
 */
public final class TextNormalizerUtil {

    /** 指纹摘要算法：SHA-256，输出 64 位十六进制小写字符串。 */
    private static final String DIGEST_ALGORITHM = "SHA-256";

    /** 十六进制字符表，用于将摘要字节转为小写十六进制文本。 */
    private static final char[] HEX_CHARS = "0123456789abcdef".toCharArray();

    private TextNormalizerUtil() {
    }

    /**
     * 对文本执行归一化处理。
     *
     * @param rawText 原始文本，允许为 null
     * @return 归一化后的文本；入参为 null 时返回空串
     */
    public static String normalize(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return "";
        }
        // 第 1、2 步：NFKC 规范化 + 固定 Locale 小写
        String canonicalText = Normalizer.normalize(rawText, Normalizer.Form.NFKC)
                .toLowerCase(Locale.ROOT);

        StringBuilder normalizedText = new StringBuilder(canonicalText.length());
        // 标记是否存在待补的空格：仅在已写入内容后补一个，天然实现首尾裁剪与连续折叠
        boolean pendingSpace = false;
        for (int offset = 0; offset < canonicalText.length(); ) {
            int codePoint = canonicalText.codePointAt(offset);
            offset += Character.charCount(codePoint);

            // 第 3 步：空白不直接写入，转为待补标记
            if (isWhitespace(codePoint)) {
                pendingSpace = !normalizedText.isEmpty();
                continue;
            }
            // 第 4 步：剔除零宽/BOM/双向控制符与 ISO 控制字符
            int characterType = Character.getType(codePoint);
            if (characterType == Character.FORMAT || Character.isISOControl(codePoint)) {
                continue;
            }
            if (pendingSpace) {
                normalizedText.append(' ');
                pendingSpace = false;
            }
            normalizedText.appendCodePoint(codePoint);
        }
        return normalizedText.toString();
    }

    /**
     * 计算文本的指纹值：先归一化，再对归一化结果做 SHA-256。
     *
     * <p>入库与在线判定都必须调用本方法，禁止直接对原文计算摘要。</p>
     *
     * @param rawText 原始文本，允许为 null
     * @return 64 位十六进制小写指纹；入参为 null 或空时返回空串的指纹
     */
    public static String fingerprint(String rawText) {
        return sha256Hex(normalize(rawText));
    }

    /**
     * 判断码点是否属于空白字符（含各类 Unicode 分隔符）。
     *
     * @param codePoint 待判断的 Unicode 码点
     * @return true 表示空白
     */
    private static boolean isWhitespace(int codePoint) {
        int characterType = Character.getType(codePoint);
        return Character.isWhitespace(codePoint)
                || characterType == Character.SPACE_SEPARATOR
                || characterType == Character.LINE_SEPARATOR
                || characterType == Character.PARAGRAPH_SEPARATOR;
    }

    /**
     * 对字符串计算 SHA-256 摘要并转为十六进制小写文本。
     *
     * @param value 待摘要的字符串，不可为 null
     * @return 64 位十六进制小写摘要
     */
    private static String sha256Hex(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance(DIGEST_ALGORITHM);
            byte[] hash = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder hex = new StringBuilder(hash.length * 2);
            for (byte item : hash) {
                hex.append(HEX_CHARS[(item >> 4) & 0x0F]);
                hex.append(HEX_CHARS[item & 0x0F]);
            }
            return hex.toString();
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("当前 JDK 不支持 SHA-256 摘要算法", ex);
        }
    }
}
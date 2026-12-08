package cn.edu.ljcul.live.engine;

import cn.edu.ljcul.live.entity.DanmakuConfig;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * 多维内容质量评分器：基础分 100，按「低质文本 / 重复刷屏 / 广告导流 / 敏感词替换」
 * 四个维度加权扣分，输出 0~100 的分数。各维度权重来自 DanmakuConfig，可后台热调。
 *
 * <p>低质文本维度做了三方面细化：常见短互动白名单、1~3 字轻扣、emoji 与标点分开统计，
 * 并补充了键盘序列/无元音串/周期重复等乱码识别，避免"好""666"被误杀而"asdfgh"被放行。</p>
 */
@Component
public class QualityScorer {

    private static final Pattern URL = Pattern.compile(
            "(?i)(https?://|www\\.|\\b[a-z0-9-]{2,}\\.(com|cn|net|org|xyz|top|cc|tv|io|me|vip|shop|link)\\b)");
    private static final Pattern PHONE = Pattern.compile("(?<!\\d)1[3-9]\\d{9}(?!\\d)");
    private static final Pattern CONTACT = Pattern.compile(
            "(?i)(加\\s*(q|v|微|微信|vx|wx|qq)|qq\\s*[:：]?\\s*\\d{5,}|微信\\s*[:：]?|vx\\s*[:：]?|私聊|加我|引流|返利|代理|日赚|兼职|刷单)");

    /** 直播场景常见短互动，命中后不再计低质（广告/重复等维度仍照常判断） */
    private static final Set<String> SHORT_WHITELIST = Set.of(
            "好", "好的", "好滴", "好嘞", "好耶", "哈", "哈哈", "哈哈哈", "哈哈哈哈",
            "6", "666", "牛", "牛啊", "支持", "好看", "谢谢", "谢啦", "晚安", "早安", "早上好", "晚上好",
            "加油", "主播加油", "太强了", "好听", "爱了", "泪目", "好家伙", "笑死", "有道理",
            "来了", "来了来了", "第一次来", "主播好", "下播了", "晚安啦", "生日快乐", "冲", "顶", "妙",
            "赞", "确实", "可以", "安排", "蹲", "求歌名", "好棒", "真棒", "打卡", "比心", "么么哒",
            "爱了爱了", "谢谢主播", "主播辛苦了", "厉害", "绝了", "起飞", "稳住", "真不错", "不错",
            "喜欢", "爱看", "再来一首", "求歌单", "主播好棒", "辛苦了", "来了老弟", "好活", "好活当赏",
            "上号", "下饭", "绝绝子", "泪目了", "太真实了", "笑不活了", "好耶好耶");

    /** 键盘行序列，用于识别 asdfgh / qwertyui / zxcvbnm 这类乱码 */
    private static final String[] KEYBOARD_ROWS = {"qwertyuiop", "asdfghjkl", "zxcvbnm"};

    public record ScoreResult(BigDecimal score, List<String> reasons) {
    }

    /** 预处理：去掉零宽字符、折叠多余空白，避免用不可见字符绕过规则 */
    public static String normalize(String raw) {
        if (raw == null) {
            return "";
        }
        return raw.replaceAll("[\\u200B-\\u200D\\uFEFF]", "")
                .replaceAll("\\s+", " ")
                .trim();
    }

    public ScoreResult score(String content, DanmakuConfig cfg, int replacedWords, boolean repeatedRecently) {
        List<String> reasons = new ArrayList<>();
        if (content == null || content.isBlank()) {
            return new ScoreResult(BigDecimal.ZERO, List.of("内容为空"));
        }
        String s = content.trim();
        int cpLen = s.codePointCount(0, s.length());
        int total = 100;

        int wLow = weight(cfg.getWeightLowQuality(), 20);
        int wRepeat = weight(cfg.getWeightRepeat(), 20);
        int wAd = weight(cfg.getWeightAd(), 40);
        int wSensitive = weight(cfg.getWeightSensitive(), 10);

        int emoji = countEmoji(s);
        int textChars = countTextChars(s);
        int punct = countPunct(s);
        boolean whitelisted = isWhitelisted(s);

        int low = 0;
        if (!whitelisted) {
            // 短文本轻扣：1 字与 2~3 字不再按"直接重罚"处理
            if (cpLen < 2) {
                low += Math.max(5, Math.round(wLow * 0.3f));
            } else if (cpLen < 4) {
                low += Math.max(3, Math.round(wLow * 0.15f));
            }
            // 标点与 emoji 分开统计：纯标点、纯表情各自定性，混排只按标点占比判断
            if (textChars == 0 && emoji == 0 && punct > 0) {
                low += wLow * 2;
            } else if (textChars == 0 && emoji > 3) {
                // 少量表情属于正常互动，连续表情刷屏才按低质处理
                low += wLow;
            } else if (textChars > 0) {
                double punctRatio = punct / (double) (textChars + punct);
                if (punctRatio > 0.7) {
                    low += wLow * 2;
                } else if (punctRatio > 0.5) {
                    low += wLow;
                }
            }
            if (cpLen >= 8 && isAllDigits(s)) {
                low += wLow;
            }
            if (looksGibberish(s)) {
                low += wLow * 2;
            }
        }
        if (low > 0) {
            total -= low;
            reasons.add("低质文本 -" + low);
        }

        // 单字符重复只在含文字时生效，避免纯表情/纯标点被二次叠加
        Map<Integer, Integer> freq = new HashMap<>();
        for (int cp : s.codePoints().toArray()) {
            freq.merge(cp, 1, Integer::sum);
        }
        int maxRepeat = freq.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        double repeatRatio = maxRepeat / (double) Math.max(cpLen, 1);
        int repeat = 0;
        if (textChars > 0) {
            if (cpLen >= 6 && repeatRatio > 0.6) {
                repeat += wRepeat * 2;
            } else if (cpLen >= 6 && repeatRatio > 0.4) {
                repeat += wRepeat;
            }
        }
        if (repeatedRecently) {
            repeat += wRepeat * 2;
        }
        if (repeat > 0) {
            total -= repeat;
            reasons.add(repeatedRecently ? "短时间内重复发送 -" + repeat : "重复刷屏特征 -" + repeat);
        }

        if (URL.matcher(s).find() || PHONE.matcher(s).find() || CONTACT.matcher(s).find()) {
            total -= wAd;
            reasons.add("广告/导流特征 -" + wAd);
        }

        if (replacedWords > 0) {
            int deduct = wSensitive * Math.min(replacedWords, 2);
            total -= deduct;
            reasons.add("敏感词替换 -" + deduct);
        }

        total = Math.max(0, Math.min(100, total));
        return new ScoreResult(
                BigDecimal.valueOf(total).setScale(2, RoundingMode.HALF_UP), reasons);
    }

    /** 分数越低越差：block < review < fold，低于折叠线但开启折叠时进入 FOLD */
    public String tier(BigDecimal score, DanmakuConfig cfg) {
        BigDecimal value = score == null ? BigDecimal.ZERO : score;
        BigDecimal block = cfg.getBlockThreshold() == null
                ? new BigDecimal("20.00") : cfg.getBlockThreshold();
        BigDecimal review = cfg.getReviewThreshold() == null
                ? new BigDecimal("45.00") : cfg.getReviewThreshold();
        BigDecimal fold = cfg.getFoldThreshold() == null
                ? new BigDecimal("70.00") : cfg.getFoldThreshold();
        if (value.compareTo(block) < 0) {
            return "BLOCK";
        }
        if (value.compareTo(review) < 0) {
            return "REVIEW";
        }
        boolean foldEnabled = cfg.getEnableFold() == null || cfg.getEnableFold() == 1;
        if (foldEnabled && value.compareTo(fold) < 0) {
            return "FOLD";
        }
        return "PASS";
    }

    private int weight(Integer value, int fallback) {
        return value == null ? fallback : Math.max(0, value);
    }

    /** 去标点/emoji/空白后与白名单比对，支持"主播加油！""好耶🎉"这类带装饰的短互动 */
    private boolean isWhitelisted(String s) {
        StringBuilder sb = new StringBuilder();
        s.codePoints().filter(Character::isLetterOrDigit).forEach(sb::appendCodePoint);
        if (sb.isEmpty()) {
            return false;
        }
        return SHORT_WHITELIST.contains(sb.toString().toLowerCase(Locale.ROOT));
    }

    private int countTextChars(String s) {
        return (int) s.codePoints().filter(Character::isLetterOrDigit).count();
    }

    private int countEmoji(String s) {
        return (int) s.codePoints().filter(QualityScorer::isEmoji).count();
    }

    /** 标点等非文字、非 emoji、非空白的字符数 */
    private int countPunct(String s) {
        return (int) s.codePoints()
                .filter(cp -> !Character.isLetterOrDigit(cp) && !Character.isWhitespace(cp) && !isEmoji(cp))
                .count();
    }

    private static boolean isEmoji(int cp) {
        return (cp >= 0x1F000 && cp <= 0x1FAFF)
                || (cp >= 0x2600 && cp <= 0x27BF)
                || (cp >= 0x2B00 && cp <= 0x2BFF)
                || (cp >= 0xFE00 && cp <= 0xFE0F)
                || (cp >= 0x1F1E6 && cp <= 0x1F1FF);
    }

    private boolean isAllDigits(String s) {
        return s.codePoints().allMatch(Character::isDigit);
    }

    /**
     * 乱码识别：仅针对纯拉丁内容，满足任一即判定——
     * 含 4 位以上键盘行序列、无元音、短周期重复（asdasd）。
     */
    private boolean looksGibberish(String s) {
        boolean hasCjk = s.codePoints().anyMatch(cp -> Character.UnicodeScript.of(cp) == Character.UnicodeScript.HAN);
        if (hasCjk) {
            return false;
        }
        String latin = s.replaceAll("[^A-Za-z]", "").toLowerCase(Locale.ROOT);
        if (latin.length() < 5 || latin.chars().distinct().count() < 3) {
            return false;
        }
        for (String row : KEYBOARD_ROWS) {
            for (int i = 0; i + 4 <= latin.length(); i++) {
                if (row.contains(latin.substring(i, i + 4))) {
                    return true;
                }
            }
        }
        if (latin.chars().noneMatch(c -> "aeiouy".indexOf(c) >= 0)) {
            return true;
        }
        for (int p = 2; p <= 4 && p * 2 <= latin.length(); p++) {
            if (latin.length() % p == 0) {
                String base = latin.substring(0, p);
                if (base.repeat(latin.length() / p).equals(latin)) {
                    return true;
                }
            }
        }
        return false;
    }
}

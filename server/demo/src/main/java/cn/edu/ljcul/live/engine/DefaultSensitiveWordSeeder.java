package cn.edu.ljcul.live.engine;

import cn.edu.ljcul.live.entity.SensitiveWord;
import cn.edu.ljcul.live.mapper.SensitiveWordMapper;
import cn.edu.ljcul.live.util.TimeUtil;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * 首次部署时词库为空，脏话完全拦不住。这里内置一组常见脏话/侮辱/风险词作为基线，
 * 仅在词库为空时写入；管理员可在后台增删调整，不会覆盖已有词条。
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class DefaultSensitiveWordSeeder implements ApplicationRunner {

    private static final Map<String, String> DEFAULTS = new LinkedHashMap<>();

    static {
        // 硬拦截：明确脏话 / 侮辱 / 色情交易
        for (String w : new String[]{
                "傻逼", "傻b", "沙比", "煞笔", "傻缺", "贱人", "婊子",
                "操你", "我操", "草泥马", "尼玛", "狗日的", "日你妈", "狗娘养的",
                "王八蛋", "杂种", "吃屎", "狗屎", "鸡巴",
                "强奸", "轮奸", "卖淫", "嫖娼",
                "sb", "cnm", "nmsl", "fuck", "shit", "bitch", "asshole", "dick", "pussy"
        }) {
            DEFAULTS.put(w, "BLOCK");
        }
        // 转人工：轻度脏话 / 侮辱 / 威胁 / 灰色交易
        for (String w : new String[]{
                "妈的", "他妈的", "你妈的", "卧槽", "我曹", "握草",
                "去死", "弄死你", "杀你", "死全家", "自杀",
                "智障", "脑残", "白痴", "神经病", "变态", "蠢货",
                "色情", "裸聊", "约炮", "一夜情", "卖片",
                "毒品", "赌博", "博彩", "代开发票", "tmd"
        }) {
            DEFAULTS.put(w, "REVIEW");
        }
    }

    private final SensitiveWordMapper mapper;
    private final SensitiveWordFilter filter;

    @Override
    public void run(ApplicationArguments args) {
        try {
            Long count = mapper.selectCount(null);
            if (count != null && count > 0) {
                return;
            }
            int inserted = 0;
            for (Map.Entry<String, String> entry : DEFAULTS.entrySet()) {
                SensitiveWord word = new SensitiveWord();
                word.setWord(entry.getKey());
                word.setLevel(entry.getValue());
                word.setEnabled(1);
                word.setCreatedAt(TimeUtil.now());
                word.setUpdatedAt(TimeUtil.now());
                try {
                    mapper.insert(word);
                    inserted++;
                } catch (DuplicateKeyException ignored) {
                    // 多实例并发初始化时由唯一键兜底
                }
            }
            filter.notifyChanged();
            log.info("默认敏感词库已初始化，共 {} 条（硬拦截/转人工分级）", inserted);
        } catch (Exception e) {
            log.warn("默认敏感词库初始化失败，可在后台手动维护：{}", e.getMessage());
        }
    }
}

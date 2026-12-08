package cn.edu.ljcul.live.engine;

import cn.edu.ljcul.live.dto.vo.DanmakuVO;
import lombok.Data;

@Data
public class Decision {

    private boolean accepted;
    private boolean pending;
    private String action;
    private String rule;
    private String ruleValue;
    private String message;
    private long retryAfterMs;
    private DanmakuVO danmaku;

    public static Decision ok(DanmakuVO vo) {
        Decision d = new Decision();
        d.setAccepted(true);
        d.setAction("PASS");
        d.setMessage("success");
        d.setDanmaku(vo);
        return d;
    }

    public static Decision pending(DanmakuVO vo, String message) {
        Decision d = new Decision();
        d.setAccepted(true);
        d.setPending(true);
        d.setAction("PENDING");
        d.setMessage(message);
        d.setDanmaku(vo);
        return d;
    }

    public static Decision reject(String action, String rule, String ruleValue,
                                  String message, long retryAfterMs) {
        Decision d = new Decision();
        d.setAccepted(false);
        d.setAction(action);
        d.setRule(rule);
        d.setRuleValue(ruleValue);
        d.setMessage(message);
        d.setRetryAfterMs(retryAfterMs);
        return d;
    }
}

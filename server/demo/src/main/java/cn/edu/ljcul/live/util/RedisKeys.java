package cn.edu.ljcul.live.util;

public final class RedisKeys {

    private RedisKeys() {
    }

    public static String online(long roomId) {
        return "live:room:" + roomId + ":online";
    }

    public static String onlineCount(long roomId) {
        return "live:room:" + roomId + ":online:count";
    }

    public static String danmakuWindow(long roomId) {
        return "live:danmaku:window:" + roomId;
    }

    /** 弹幕窗口内的发送尝试数（含被拒），用于判断刷屏与过载 */
    public static String danmakuAttemptWindow(long roomId) {
        return "live:danmaku:window:" + roomId + ":attempts";
    }

    public static String pace(long roomId, long userId) {
        return "live:danmaku:pace:" + roomId + ":" + userId;
    }

    /** 最近一条弹幕内容，用于识别短时间重复刷屏 */
    public static String danmakuLast(long roomId, long userId) {
        return "live:danmaku:last:" + roomId + ":" + userId;
    }

    /** AI 审核：当日调用量 */
    public static String aiUsed(String day) {
        return "live:ai:used:" + day;
    }

    /** AI 审核：当日分项计数（call/pass/block/review/error/skipped/cache/latency_sum/latency_count） */
    public static String aiStat(String day, String name) {
        return "live:ai:stat:" + day + ":" + name;
    }

    /** AI 审核：内容结论缓存 */
    public static String aiCache(String hash) {
        return "live:ai:cache:" + hash;
    }

    /** AI 审核：按房间、按秒的调用配额 */
    public static String aiRate(long roomId, long epochSecond) {
        return "live:ai:rate:" + roomId + ":" + epochSecond;
    }

    /** AI 审核前的房间准入窗口 */
    public static String aiAdmission(long roomId) {
        return "live:ai:admission:" + roomId;
    }

    public static String config(long roomId) {
        return "live:danmaku:config:" + roomId;
    }

    public static String tokenBlacklist(String jti) {
        return "live:token:blacklist:" + jti;
    }

    /** 该用户在此时间点之前签发的 token 全部失效（禁用/改角色/改密时写入） */
    public static String tokenInvalidBefore(long userId) {
        return "live:token:invalid-before:" + userId;
    }

    public static String loginFail(String ip, String username) {
        return "live:login:fail:" + ip + ":" + username;
    }

    public static String likePace(long roomId, long userId) {
        return "live:like:pace:" + roomId + ":" + userId;
    }

    public static String overloadNotify(long roomId) {
        return "live:danmaku:overload-notify:" + roomId;
    }

    public static String wordVersion() {
        return "live:sensitive-word:version";
    }

    /** 主播获取 WHIP 推流凭证后写入，SRS on_publish 回调时校验 */
    public static String whipGrant(String stream) {
        return "live:whip:grant:" + stream;
    }

    /** 当前活跃的 WHIP 推流会话（client_id），用于忽略旧会话的 on_unpublish */
    public static String whipSession(String stream) {
        return "live:whip:session:" + stream;
    }
}

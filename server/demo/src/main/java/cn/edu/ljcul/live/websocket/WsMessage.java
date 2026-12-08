package cn.edu.ljcul.live.websocket;

import lombok.Data;

import java.io.Serializable;

@Data
public class WsMessage implements Serializable {

    private String type;
    private Long roomId;
    private Object data;
    private long timestamp = System.currentTimeMillis();
    /** 发布实例标识，用于避免 Pub/Sub 回环重复广播 */
    private String source;

    public static WsMessage of(String type, Long roomId, Object data) {
        WsMessage m = new WsMessage();
        m.setType(type);
        m.setRoomId(roomId);
        m.setData(data);
        return m;
    }
}

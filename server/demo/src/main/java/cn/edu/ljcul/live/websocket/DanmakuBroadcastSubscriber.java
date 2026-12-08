package cn.edu.ljcul.live.websocket;

import lombok.RequiredArgsConstructor;
import org.springframework.data.redis.connection.Message;
import org.springframework.data.redis.connection.MessageListener;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class DanmakuBroadcastSubscriber implements MessageListener {

    private final DanmakuBroadcaster broadcaster;

    @Override
    public void onMessage(Message message, byte[] pattern) {
        broadcaster.onRemote(message.getBody());
    }
}

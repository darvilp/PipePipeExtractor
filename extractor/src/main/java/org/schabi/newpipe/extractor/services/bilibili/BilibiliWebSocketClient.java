package org.schabi.newpipe.extractor.services.bilibili;

import com.grack.nanojson.JsonObject;
import com.grack.nanojson.JsonParser;
import com.grack.nanojson.JsonParserException;

import org.java_websocket.client.WebSocketClient;
import org.java_websocket.drafts.Draft_6455;
import org.java_websocket.handshake.ServerHandshake;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.ScheduledThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class BilibiliWebSocketClient {
    private static final ScheduledThreadPoolExecutor TIMERS = new ScheduledThreadPoolExecutor(1, task -> {
        final Thread thread = new Thread(task, "BilibiliChat");
        thread.setDaemon(true);
        return thread;
    });
    static {
        TIMERS.setRemoveOnCancelPolicy(true);
    }
    private static final int MAX_PENDING = 300;
    private final String token;
    volatile WrappedWebSocketClient webSocketClient;
    long id;
    private boolean shouldStop;

    private final ArrayDeque<JsonObject> messages = new ArrayDeque<>();

    public class WrappedWebSocketClient extends WebSocketClient {
        private ScheduledFuture<?> timer;
        private boolean started;

        public WrappedWebSocketClient() throws URISyntaxException {
            super(new URI("wss://broadcastlv.chat.bilibili.com/sub"), new Draft_6455(),
                    BilibiliService.getWebSocketHeaders(), 15_000);
            setConnectionLostTimeout(0);
            setDnsResolver(uri -> {
                // Cancellation may precede creation of the socket on the connect thread.
                synchronized (BilibiliWebSocketClient.this) {
                    if (shouldStop || webSocketClient != this) {
                        throw new UnknownHostException("Chat disconnected");
                    }
                }
                return InetAddress.getByName(uri.getHost());
            });
        }

        private void startConnection() {
            if (started || isOpen()) return;
            started = true;
            timer = TIMERS.schedule(() -> {
                if (!isOpen()) terminate();
            }, 15, TimeUnit.SECONDS);
            // Java-WebSocket performs DNS, TCP and the handshake on its connect/read thread.
            connect();
        }

        private void terminate() {
            closeConnection(-1, "Scheduled terminate");
            // Before the handshake there may be no writer thread to close a blocked socket.
            final Socket socket = getSocket();
            if (socket != null) {
                try {
                    socket.close();
                } catch (IOException ignored) {
                    // Already closed.
                }
            }
        }

        public byte[] encode(String data, int op) throws IOException {
            byte[] dataByte = data.getBytes(StandardCharsets.UTF_8);
            int length = dataByte.length;
            byte[] result = {0, 0, 0, 0, 0, 16, 0, 1, 0, 0, 0, (byte) op, 0, 0, 0, 1};
            for(int i = 0; i < 4; i++){
                result[i] = (byte) ((16 + length)/Math.pow(256, 3 - i));
            }
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream( );
            outputStream.write(result);
            outputStream.write(dataByte);
            return outputStream.toByteArray();
        }
        public int readInt(byte[] bytes, int start, int len){
            int result = 0;
            for(int i=len - 1;i >= 0;i--){
                result += Math.pow(256,len - i - 1) * bytes[start + i];
            }
            return result;
        }
        public String authPacket(){
            return  String.format("{\"uid\":0,\"roomid\":%s,\"protover\":3,\"platform\":\"web\",\"clientver\":\"1.4.0\",\"type\":2, \"key\":\"%s\"}", id, token);
        }

        @Override
        public void onOpen(ServerHandshake handshakedata) {
            synchronized (BilibiliWebSocketClient.this) {
                if (shouldStop || webSocketClient != this || !isOpen()) {
                    close();
                    return;
                }
                try {
                    send(encode(authPacket(), 7));
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
                stopTimer();
                timer = TIMERS.scheduleWithFixedDelay(this::sendHeartbeat, 30, 30, TimeUnit.SECONDS);
            }
        }

        void sendHeartbeat() {
            synchronized (BilibiliWebSocketClient.this) {
                if (timer == null || shouldStop || webSocketClient != this || !isOpen()) {
                    return;
                }
                try {
                    send(encode("", 2));
                } catch (IOException e) {
                    onError(e);
                }
            }
        }

        @Override
        public void onMessage(String message) {

        }

        @Override
        public void onMessage(ByteBuffer byteBuffer) {
            if (webSocketClient != this || byteBuffer.remaining() < 16) return;
            byte[] data = byteBuffer.array();
            int op = readInt(data,8,4);
            if(op != 5){
                return ;
            }
            int type = readInt(data, 6,2);
            byte[] body = Arrays.copyOfRange(data, 16, data.length);
            final String rawJson;
            if(type == 0){
                rawJson = new String(body);
            } else if (type == 2) {
                rawJson = new String(utils.decompressZlib(body));
            } else if (type == 3) {
                try {
                    rawJson = utils.decompressBrotli(body);
                } catch (IOException e) {
                    throw new RuntimeException(e);
                }
            } else {
                return;
            }
            final String regex = "[\\x00-\\x1f]+";

            String[] groups = rawJson.split(regex);
            for(String group:groups){
                JsonObject result = null;
                try{
                    result = JsonParser.object().from(group);
                    final String cmd = result.getString("cmd", "");
                    if (!cmd.equals("DANMU_MSG") && !cmd.contains("SUPER_CHAT_MESSAGE")) continue;
                    synchronized (BilibiliWebSocketClient.this) {
                        if (shouldStop || webSocketClient != this) return;
                        if (messages.size() == MAX_PENDING) messages.removeFirst();
                        messages.addLast(result);
                    }
                } catch (JsonParserException ignored) {

                }
            }
        }

        @Override
        public void onClose(int code, String reason, boolean remote) {
            stopTimer();
            if (code != -1) {
                try {
                    reconnectIfCurrent(this);
                } catch (URISyntaxException e) {
                    throw new RuntimeException(e);
                }
            }
        }

        @Override
        public void onError(Exception ex) {
            System.out.println(ex.fillInStackTrace());
        }
        public void stopTimer() {
            synchronized (BilibiliWebSocketClient.this) {
                if (timer != null) {
                    timer.cancel(false);
                    timer = null;
                }
            }
        }
    }
    public BilibiliWebSocketClient(long id, String token) throws URISyntaxException {
        this.id = id;
        this.token = token;
        webSocketClient = new WrappedWebSocketClient();
    }

    public WrappedWebSocketClient getWebSocketClient() {
        return webSocketClient;
    }
    public void wrappedReconnect() throws URISyntaxException {
        reconnectIfCurrent(null);
    }

    private synchronized void reconnectIfCurrent(WrappedWebSocketClient closed)
            throws URISyntaxException {
        if (closed != null && (closed != webSocketClient || shouldStop)) return;
        if (closed != null || shouldStop || webSocketClient.isClosed()) {
            webSocketClient.stopTimer();
            webSocketClient = new WrappedWebSocketClient();
        }
        shouldStop = false;
        webSocketClient.startConnection();
    }

    public synchronized ArrayList<JsonObject> getMessages() {
        if (!shouldStop) webSocketClient.startConnection();
        final ArrayList<JsonObject> batch = new ArrayList<>(messages);
        messages.clear();
        return batch;
    }

    public synchronized void disconnect() {
        if (shouldStop) return;
        shouldStop = true;
        webSocketClient.stopTimer();
        messages.clear();
        if (webSocketClient.started || webSocketClient.isOpen()) {
            TIMERS.execute(webSocketClient::terminate);
        }
    }
}

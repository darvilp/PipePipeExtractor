package org.schabi.newpipe.extractor.services.bilibili;

import org.junit.jupiter.api.Test;

import java.net.URISyntaxException;
import java.nio.ByteBuffer;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BilibiliHeartbeatTest {
    private static final class Socket extends BilibiliWebSocketClient.WrappedWebSocketClient {
        private int sends;
        private int authentications;
        private boolean open = true;

        Socket(BilibiliWebSocketClient client) throws URISyntaxException {
            client.super();
        }

        @Override
        public boolean isOpen() {
            return open;
        }

        @Override
        public void send(byte[] data) {
            if (data[11] == 7) {
                authentications++;
                return;
            }
            assertEquals(2, data[11]);
            if (++sends > 2) {
                throw new AssertionError("Repeated send in a single heartbeat");
            }
        }
    }

    @Test
    void dropsStaleMessagesAndLimitsUnreadChat() throws Exception {
        final BilibiliWebSocketClient client = new BilibiliWebSocketClient(1, "test");
        final Socket old = new Socket(client);
        final Socket current = new Socket(client);
        client.webSocketClient = current;
        final ByteBuffer packet = ByteBuffer.wrap(current.encode("{\"cmd\":\"DANMU_MSG\"}", 5));
        packet.putShort(6, (short) 0); // Server sends uncompressed JSON with version zero.
        old.onMessage(packet);
        assertEquals(0, client.getMessages().size());
        for (int i = 0; i < 400; i++) current.onMessage(packet);
        assertEquals(300, client.getMessages().size());
        assertEquals(0, client.getMessages().size());
    }

    @Test
    void sendsOncePerTickOnlyForCurrentOpenSocket() throws Exception {
        final BilibiliWebSocketClient client = new BilibiliWebSocketClient(1, "test");
        final Socket first = new Socket(client);
        client.webSocketClient = first;
        final Socket replacement = new Socket(client);
        try {
            first.onOpen(null);
            assertEquals(1, first.authentications);
            assertEquals(0, first.sends);
            first.sendHeartbeat();
            assertEquals(1, first.sends);
            first.sendHeartbeat();
            client.webSocketClient = replacement;
            replacement.onOpen(null);
            first.sendHeartbeat();
            first.onClose(1000, "stale", true);
            assertEquals(replacement, client.getWebSocketClient());
            assertEquals(2, first.sends);
            replacement.open = false;
            replacement.sendHeartbeat();
            replacement.open = true;
            replacement.onClose(-1, "closed", false);
            replacement.sendHeartbeat();
        } finally {
            first.stopTimer();
            replacement.stopTimer();
        }
        assertEquals(0, replacement.sends);
    }
}

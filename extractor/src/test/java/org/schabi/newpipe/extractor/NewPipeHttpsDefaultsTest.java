package org.schabi.newpipe.extractor;

import org.junit.jupiter.api.Test;

import javax.net.ssl.HostnameVerifier;
import javax.net.ssl.HttpsURLConnection;
import javax.net.ssl.SSLSocketFactory;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertSame;

class NewPipeHttpsDefaultsTest {
    @Test
    void initializationPreservesHttpsDefaults() {
        assertPreservesHttpsDefaults(() -> NewPipe.init(NewPipe.getDownloader(),
                NewPipe.getPreferredLocalization(), NewPipe.getPreferredContentCountry()));
    }

    @Test
    @SuppressWarnings("deprecation")
    void legacyMethodPreservesHttpsDefaults() {
        assertPreservesHttpsDefaults(NewPipe::trustEveryone);
    }

    private static void assertPreservesHttpsDefaults(final Runnable action) {
        final HostnameVerifier verifier = HttpsURLConnection.getDefaultHostnameVerifier();
        final SSLSocketFactory sockets = HttpsURLConnection.getDefaultSSLSocketFactory();
        try {
            action.run();
            assertAll(
                    () -> assertSame(verifier, HttpsURLConnection.getDefaultHostnameVerifier()),
                    () -> assertSame(sockets, HttpsURLConnection.getDefaultSSLSocketFactory()));
        } finally {
            HttpsURLConnection.setDefaultHostnameVerifier(verifier);
            HttpsURLConnection.setDefaultSSLSocketFactory(sockets);
        }
    }
}

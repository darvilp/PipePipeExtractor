package org.schabi.newpipe.extractor.plugin;

import org.junit.jupiter.api.Test;
import org.schabi.newpipe.extractor.stream.StreamInfoItemExtractor;
import org.schabi.newpipe.extractor.stream.StreamInfoItemsCollector;

import java.lang.reflect.Proxy;

import static org.junit.jupiter.api.Assertions.*;

class LegacyPluginTest {
    @Test
    void skipsAdsBeforeReadingMetadataFromAnOlderPlugin() {
        final StreamInfoItemExtractor ad = (StreamInfoItemExtractor) Proxy.newProxyInstance(
                getClass().getClassLoader(), new Class<?>[]{StreamInfoItemExtractor.class},
                (proxy, method, args) -> {
                    if ("isAd".equals(method.getName())) {
                        return true;
                    }
                    throw new AssertionError("Read ad metadata: " + method.getName());
                });
        final StreamInfoItemsCollector collector = new StreamInfoItemsCollector(1);
        collector.commit(ad);
        assertTrue(collector.getItems().isEmpty());
        assertTrue(collector.getErrors().isEmpty());
    }

    @Test
    void keepsLoginDataOutOfRegularSettings() throws PluginException {
        final String manifest = """
                {"pluginId":"org.test.plugin","name":"Example","author":"Example","apiVersion":"1.3",
                 "versionCode":1,"entryClass":"org.test.Service","login":{"type":"token","key":"secret"},
                 "settings":[{"key":"show","type":"boolean","title":"Show"}]}
                """;
        assertNotNull(PluginManifest.parse(manifest).getLogin());
        for (final String key : new String[]{"secret", PluginLogin.FUNCTIONS_KEY,
                PluginLogin.OVERRIDE_ENABLED_KEY, PluginLogin.OVERRIDE_VALUE_KEY}) {
            assertThrows(PluginException.class, () -> PluginManifest.parse(
                    manifest.replace("show", key)));
        }
    }
}

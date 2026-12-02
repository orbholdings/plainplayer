package com.plainplayer.app;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.atomic.AtomicInteger;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 34)
public final class VpnIpCheckClientTest {
    @Test public void acceptsIpv4AndIpv6Json() throws Exception {
        assertEquals("4:203.0.113.7",
                VpnIpCheckClient.parseResponse("{\"ip\":\"203.0.113.7\"}").comparisonKey);
        assertTrue(VpnIpCheckClient.parseResponse(
                "{\"ip\":\"2001:db8::7\"}").comparisonKey.startsWith("6:"));
    }

    @Test public void rejectsHostnamesAndInvalidResponses() throws Exception {
        for (String response : new String[]{"{}", "{\"ip\":\"example.com\"}", "not json"}) {
            try {
                VpnIpCheckClient.parseResponse(response);
                fail("Accepted invalid IP response: " + response);
            } catch (IOException expected) { }
        }
    }

    @Test public void retriesTheIpv4EndpointWhenTheUniversalEndpointFails() throws Exception {
        AtomicInteger calls = new AtomicInteger();
        VpnIpCheckClient client = new VpnIpCheckClient(endpoint -> {
            if (calls.getAndIncrement() == 0) throw new IOException("First endpoint unavailable");
            return new FakeConnection("{\"ip\":\"198.51.100.9\"}", 200);
        });
        assertEquals("198.51.100.9", client.fetchPublicIp().ip);
        assertEquals(2, calls.get());
    }

    @Test public void storesOnlyAFingerprintAndComparesTheVpnExit() throws Exception {
        Context context = RuntimeEnvironment.getApplication();
        context.getSharedPreferences(VpnIpCheckStore.PREFS, 0).edit().clear().commit();
        VpnIpCheckStore store = new VpnIpCheckStore(context);
        VpnIpCheckClient.Result direct = VpnIpCheckClient.parseResponse(
                "{\"ip\":\"203.0.113.7\"}");
        store.saveDirect(direct);
        assertTrue(store.hasDirectBaseline());
        assertTrue(store.matchesDirect(direct));
        assertFalse(store.matchesDirect(VpnIpCheckClient.parseResponse(
                "{\"ip\":\"198.51.100.9\"}")));
        assertFalse(context.getSharedPreferences(VpnIpCheckStore.PREFS, 0)
                .getAll().toString().contains("203.0.113.7"));
    }

    private static final class FakeConnection extends HttpURLConnection {
        private final byte[] body;
        private final int status;

        FakeConnection(String body, int status) throws IOException {
            super(new URL("https://api64.ipify.org?format=json"));
            this.body = body.getBytes(StandardCharsets.UTF_8);
            this.status = status;
        }

        @Override public int getResponseCode() { return status; }
        @Override public InputStream getInputStream() { return new ByteArrayInputStream(body); }
        @Override public void disconnect() { }
        @Override public boolean usingProxy() { return false; }
        @Override public void connect() { }
    }
}

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;

import info.litedoge.wallet.core.Hashes;
import info.litedoge.wallet.core.LightChain;
import info.litedoge.wallet.core.Tx;

/** Verifies the explorer response shape and the two-pass unspent-output derivation. */
public final class LightChainTest {

    private static final String ADDRESS = "dZDmszWMmPQKGTv6afW167UkFzppzhZBSf";
    private static final String OTHER = "dOtherAddressForTheTestOnly";

    public static void main(String[] args) throws Exception {
        final String script = Hashes.hex(Tx.addressToScript(ADDRESS));
        final String otherScript = "76a914" + repeat("11", 20) + "88ac";
        final String body = history(script, otherScript);

        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/getblockcount", new HttpHandler() {
            public void handle(HttpExchange exchange) {
                respond(exchange, "103");
            }
        });
        server.createContext("/ext/getaddresstxs/", new HttpHandler() {
            public void handle(HttpExchange exchange) {
                respond(exchange, body);
            }
        });
        server.start();

        try {
            LightChain chain = new LightChain("http://127.0.0.1:" + server.getAddress().getPort());
            check(chain.getBlockCount() == 103, "reads the explorer height");

            JSONArray utxos = chain.listUnspent(ADDRESS);
            check(utxos.length() == 1, "only the live output remains, found " + utxos.length());
            JSONObject utxo = utxos.getJSONObject(0);
            check("cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc"
                    .equals(utxo.getString("txid")), "keeps the unspent txid");
            check(utxo.getInt("vout") == 0, "keeps the output index");
            check("2.50000000".equals(utxo.getString("amount")), "formats 2.5 LDOGE");
            check(script.equals(utxo.getString("scriptPubKey")), "uses the address script");
            check(utxo.getInt("confirmations") == 1, "computes confirmations from blockindex");

            JSONObject info = chain.getInfo();
            check(info.getBoolean("light"), "reports light mode");
            check(info.getLong("blocks") == 103, "reports the explorer height");
        } finally {
            server.stop(0);
        }
        System.out.println("PASS LightChainTest");
    }

    private static String history(String script, String otherScript) {
        return "["
                + "{\"txid\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\","
                + "\"confirmations\":3,\"blockindex\":100,"
                + "\"vin\":[{\"txid\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"vout\":0}],"
                + "\"vout\":["
                + "{\"n\":0,\"value\":\"10.00000000\",\"scriptPubKey\":{\"hex\":\"" + script
                + "\",\"addresses\":[\"" + ADDRESS + "\"]}},"
                + "{\"n\":1,\"value\":\"5.00000000\",\"scriptPubKey\":{\"hex\":\"" + otherScript
                + "\",\"addresses\":[\"" + OTHER + "\"]}}]},"
                + "{\"txid\":\"cccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccccc\","
                + "\"confirmations\":1,\"blockindex\":102,\"vin\":[],"
                + "\"vout\":[{\"n\":0,\"value\":\"2.50000000\",\"scriptPubKey\":{\"hex\":\""
                + script + "\"}}]},"
                + "{\"txid\":\"dddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddddd\","
                + "\"confirmations\":0,\"vin\":["
                + "{\"txid\":\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\",\"vout\":0}],"
                + "\"vout\":[{\"n\":1,\"value\":\"1.00000000\",\"scriptPubKey\":{\"hex\":\""
                + otherScript + "\",\"addresses\":[\"" + OTHER + "\"]}}]}"
                + "]";
    }

    private static String repeat(String text, int count) {
        StringBuilder builder = new StringBuilder(text.length() * count);
        for (int i = 0; i < count; i++) {
            builder.append(text);
        }
        return builder.toString();
    }

    private static void respond(HttpExchange exchange, String body) {
        try {
            byte[] bytes = body.getBytes(Charset.forName("UTF-8"));
            exchange.getResponseHeaders().set("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            OutputStream out = exchange.getResponseBody();
            out.write(bytes);
            out.close();
        } catch (Exception e) {
            exchange.close();
        }
    }

    private static void check(boolean condition, String message) {
        if (!condition) {
            throw new AssertionError("FAIL " + message);
        }
    }
}

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.Charset;

import info.litedoge.wallet.core.Rpc;

/** Exercises getblockhash, getblock and getrawtransaction through the real Rpc client. */
public final class RpcExplorerTest {

    public static void main(String[] args) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", new HttpHandler() {
            public void handle(HttpExchange exchange) {
                try {
                    String method = new JSONObject(read(exchange.getRequestBody()))
                            .optString("method", "");
                    respond(exchange, response(method));
                } catch (Exception e) {
                    exchange.close();
                }
            }
        });
        server.start();

        try {
            Rpc rpc = new Rpc("127.0.0.1", server.getAddress().getPort(), "user", "pass");
            check(rpc.getBlockCount() == 100, "getblockcount");
            check("block-hash".equals(rpc.getBlockHash(100)), "getblockhash");

            JSONObject block = rpc.getBlock("block-hash");
            check(block.getLong("height") == 100, "block height");
            check(block.getJSONArray("tx").length() == 2, "block tx list");

            JSONObject tx = rpc.getRawTransaction("tx-one");
            check("tx-one".equals(tx.getString("txid")), "txid");
            check(tx.getJSONArray("vout").length() == 1, "tx outputs");
        } finally {
            server.stop(0);
        }
        System.out.println("PASS RpcExplorerTest");
    }

    private static String response(String method) {
        try {
            JSONObject response = new JSONObject();
            response.put("id", 1);
            response.put("error", JSONObject.NULL);
            if ("getblockcount".equals(method)) {
                response.put("result", 100);
            } else if ("getblockhash".equals(method)) {
                response.put("result", "block-hash");
            } else if ("getblock".equals(method)) {
                JSONObject block = new JSONObject();
                block.put("height", 100);
                block.put("hash", "block-hash");
                block.put("time", 1700000000L);
                block.put("difficulty", 1.25);
                block.put("size", 512);
                JSONArray txs = new JSONArray();
                txs.put("tx-one");
                txs.put("tx-two");
                block.put("tx", txs);
                response.put("result", block);
            } else if ("getrawtransaction".equals(method)) {
                JSONObject tx = new JSONObject();
                tx.put("txid", "tx-one");
                tx.put("confirmations", 3);
                tx.put("time", 1700000000L);
                JSONArray outputs = new JSONArray();
                JSONObject output = new JSONObject();
                output.put("n", 0);
                output.put("value", "2.50000000");
                JSONObject script = new JSONObject();
                JSONArray addresses = new JSONArray();
                addresses.put("dAddress");
                script.put("addresses", addresses);
                output.put("scriptPubKey", script);
                outputs.put(output);
                tx.put("vout", outputs);
                tx.put("vin", new JSONArray().put(new JSONObject().put("coinbase", "00")));
                response.put("result", tx);
            } else {
                response.put("error", new JSONObject().put("code", -32601)
                        .put("message", "method not found"));
            }
            return response.toString();
        } catch (Exception e) {
            return "{\"result\":null,\"error\":{\"code\":-1,\"message\":\"test error\"}}";
        }
    }

    private static String read(InputStream in) throws Exception {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[4096];
        int n;
        while ((n = in.read(buffer)) >= 0) {
            out.write(buffer, 0, n);
        }
        return out.toString("UTF-8");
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

import json, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

START = time.time()
ADDR = "dZDmszWMmPQKGTv6afW167UkFzppzhZBSf"
TXID = "ab" * 32

def call(method, params):
    if method == "getinfo":
        return {"connections": 8, "protocolversion": 70002, "testnet": False, "blocks": 123456}
    if method == "getblockcount":
        return 123456
    if method == "getstakinginfo":
        return {"staking": True, "weight": 1000, "netstakeweight": 100000}
    if method == "getnewaddress":
        return ADDR
    if method == "validateaddress":
        return {"isvalid": True, "address": params[0] if params else ""}
    if method == "getreceivedbyaddress":
        minconf = int(params[1]) if len(params) > 1 else 0
        elapsed = time.time() - START
        if elapsed > 8:
            return 10.0
        if minconf == 0 and elapsed > 4:
            return 10.0
        return 0.0
    if method == "listunspent":
        elapsed = time.time() - START
        if elapsed > 4:
            return [{"address": ADDR, "txid": TXID, "amount": 10.0,
                     "confirmations": 1 if elapsed > 8 else 0, "scriptPubKey": ""}]
        return []
    raise RuntimeError("unknown method " + method)

class Handler(BaseHTTPRequestHandler):
    def do_POST(self):
        length = int(self.headers.get("Content-Length", "0"))
        req = json.loads(self.rfile.read(length))
        try:
            result = call(req.get("method"), req.get("params") or [])
            body = json.dumps({"result": result, "error": None, "id": req.get("id")}).encode()
            self.send_response(200)
        except Exception as e:
            body = json.dumps({"result": None, "error": {"code": -1, "message": str(e)},
                               "id": req.get("id")}).encode()
            self.send_response(500)
        self.send_header("Content-Type", "application/json")
        self.send_header("Content-Length", str(len(body)))
        self.end_headers()
        self.wfile.write(body)

    def log_message(self, fmt, *args):
        pass

ThreadingHTTPServer(("0.0.0.0", 17015), Handler).serve_forever()

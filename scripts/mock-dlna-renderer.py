#!/usr/bin/env python3
"""A minimal UPnP MediaRenderer for CI. It serves a device description and records every AVTransport action it gets.
Usage: mock-dlna-renderer.py PORT LOGFILE"""
import re, sys, threading, time
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer

port, logfile = int(sys.argv[1]), sys.argv[2]
AV = "urn:schemas-upnp-org:service:AVTransport:1"
RC = "urn:schemas-upnp-org:service:RenderingControl:1"
state = {"transport": "STOPPED", "since": time.time(), "offset": 0, "volume": 30}
lock = threading.Lock()
open(logfile, "w").close()

DESCRIPTION = f"""<?xml version="1.0"?>
<root xmlns="urn:schemas-upnp-org:device-1-0"><specVersion><major>1</major><minor>0</minor></specVersion>
<device><deviceType>urn:schemas-upnp-org:device:MediaRenderer:1</deviceType><friendlyName>Plyra Test TV</friendlyName>
<UDN>uuid:plyra-test-renderer</UDN><serviceList><service><serviceType>{AV}</serviceType>
<serviceId>urn:upnp-org:serviceId:AVTransport</serviceId><controlURL>/ctl/AVTransport</controlURL>
<eventSubURL>/evt/AVTransport</eventSubURL><SCPDURL>/scpd.xml</SCPDURL></service>
<service><serviceType>{RC}</serviceType><serviceId>urn:upnp-org:serviceId:RenderingControl</serviceId>
<controlURL>/ctl/RenderingControl</controlURL><eventSubURL>/evt/RenderingControl</eventSubURL><SCPDURL>/rc.xml</SCPDURL></service></serviceList></device></root>"""

def clock(seconds):
    return "%d:%02d:%02d" % (seconds // 3600, seconds % 3600 // 60, seconds % 60)

def reply(action, inner="", ns=AV):
    return (f'<?xml version="1.0"?><s:Envelope xmlns:s="http://schemas.xmlsoap.org/soap/envelope/" '
            f's:encodingStyle="http://schemas.xmlsoap.org/soap/encoding/"><s:Body><u:{action}Response xmlns:u="{ns}">'
            f'{inner}</u:{action}Response></s:Body></s:Envelope>')

class Handler(BaseHTTPRequestHandler):
    protocol_version = "HTTP/1.1"
    def log_message(self, *args): pass
    def send(self, body, kind="text/xml; charset=utf-8"):
        data = body.encode()
        self.send_response(200)
        self.send_header("Content-Type", kind); self.send_header("Content-Length", str(len(data))); self.send_header("Connection", "close")
        self.end_headers(); self.wfile.write(data)
    def do_GET(self):
        self.send(DESCRIPTION) if self.path == "/desc.xml" else self.send_error(404)
    def do_POST(self):
        body = self.rfile.read(int(self.headers.get("Content-Length", 0))).decode()
        action = self.headers.get("SOAPACTION", "").strip('"').split("#")[-1]
        with open(logfile, "a") as f:
            uri = re.search(r"<CurrentURI>(.*?)</CurrentURI>", body)
            vol = re.search(r"<DesiredVolume>(\d+)</DesiredVolume>", body)
            f.write(f"ACTION {action}" + (f" URI {uri.group(1)}" if uri else "") + (f" VOLUME {vol.group(1)}" if vol else "") + "\n")
        with lock:
            if action == "Play": state.update(transport="PLAYING", since=time.time())
            elif action == "Pause": state.update(offset=state["offset"] + int(time.time() - state["since"]), transport="PAUSED_PLAYBACK")
            elif action == "Stop": state.update(transport="STOPPED", offset=0)
            position = state["offset"] + (int(time.time() - state["since"]) if state["transport"] == "PLAYING" else 0)
        if vol:
            state["volume"] = int(vol.group(1))
        if action == "GetVolume":
            self.send(reply(action, f"<CurrentVolume>{state['volume']}</CurrentVolume>", RC))
        elif action == "SetVolume":
            self.send(reply(action, "", RC))
        elif action == "GetPositionInfo":
            self.send(reply(action, f"<Track>1</Track><TrackDuration>0:01:00</TrackDuration><RelTime>{clock(position)}</RelTime>"))
        elif action == "GetTransportInfo":
            self.send(reply(action, f"<CurrentTransportState>{state['transport']}</CurrentTransportState><CurrentTransportStatus>OK</CurrentTransportStatus><CurrentSpeed>1</CurrentSpeed>"))
        else:
            self.send(reply(action))

ThreadingHTTPServer(("0.0.0.0", port), Handler).serve_forever()

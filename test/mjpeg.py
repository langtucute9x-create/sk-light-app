#!/usr/bin/env python3
"""May chu MJPEG gia lam camera Wi-Fi cho may ao: phat lien tuc mot canh duong ve bang tay (mat duong, vach ke, mot hinh hop tien lai gan).
Chua co video duong that; khi co thi thay ham frame() bang doc khung tu video."""
import io, time, math
from http.server import BaseHTTPRequestHandler, HTTPServer
from socketserver import ThreadingMixIn
from PIL import Image, ImageDraw

W, H = 1280, 720
def frame(t):
    im = Image.new("RGB", (W, H), (150, 185, 225)); d = ImageDraw.Draw(im)
    hy = H // 2
    d.rectangle([0, hy, W, H], fill=(70, 72, 78))
    d.polygon([(W // 2 - 8, hy), (W // 2 + 8, hy), (W // 2 + 420, H), (W // 2 - 420, H)], fill=(58, 60, 66))
    for k in range(8):                                   # vach lan dut, chay ve phia minh
        z = ((k + (t * 1.5) % 1) / 8) ** 2.2
        y = hy + z * (H - hy); w = 4 + z * 14
        for s in (-1, 1):
            x = W // 2 + s * (8 + z * 412)
            d.rectangle([x - w / 2, y, x + w / 2, y + 6 + z * 40], fill=(235, 235, 235))
    z = 0.25 + 0.2 * math.sin(t * 0.5)                   # "xe" phia truoc: hop toi mau, luc gan luc xa
    cy = hy + z * (H - hy); cw = 60 + z * 520; ch = cw * 0.8
    d.rectangle([W / 2 - cw / 2, cy - ch, W / 2 + cw / 2, cy], fill=(150, 20, 25))
    d.rectangle([W / 2 - cw * 0.38, cy - ch * 0.92, W / 2 + cw * 0.38, cy - ch * 0.55], fill=(30, 40, 60))
    d.text((20, 20), "SK TEST %.1f" % t, fill=(255, 255, 255))
    b = io.BytesIO(); im.save(b, "JPEG", quality=80); return b.getvalue()

class Hd(BaseHTTPRequestHandler):
    def log_message(self, *a): pass
    def do_GET(self):
        self.send_response(200); self.send_header("Content-Type", "multipart/x-mixed-replace; boundary=f"); self.end_headers()
        t0 = time.time()
        try:
            while True:
                j = frame(time.time() - t0)
                self.wfile.write(b"--f\r\nContent-Type: image/jpeg\r\nContent-Length: %d\r\n\r\n" % len(j)); self.wfile.write(j); self.wfile.write(b"\r\n")
                time.sleep(0.1)
        except Exception: pass

class Srv(ThreadingMixIn, HTTPServer): daemon_threads = True
Srv(("0.0.0.0", 8099), Hd).serve_forever()

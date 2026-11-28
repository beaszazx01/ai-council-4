# AI Council 4 — Server-Side Backend Proxy

เซิร์ฟเวอร์ตัวกลางสำหรับรับคำขอจากแอป Android **AI Council 4** ผ่าน HTTPS แล้วส่งต่อไปยัง OpenRouter (`:free` เท่านั้น) และผู้ให้บริการเสริมอื่น ๆ โดยเก็บ API Key ไว้ใน Server Environment Secrets เท่านั้น

สำหรับคู่มือการ Deploy ทีละขั้นสำหรับมือใหม่ (ทำผ่านเว็บเบราว์เซอร์ได้ ใช้บริการ Free Tier) กรุณาอ่านที่ไฟล์ **`DEPLOY.md`** ในโฟลเดอร์นี้

## Endpoints
- `GET /` — สถานะเบื้องต้นสำหรับเปิดตรวจในเบราว์เซอร์
- `GET /health` — Health check endpoint (`{"ok":true,"service":"ai-council-4-backend","status":"healthy",...}`)
- `GET /v1/providers/status` — คืนค่าสถานะความพร้อม (`true`/`false`) ของแต่ละ Provider โดยไม่เปิดเผย Key
- `POST /v1/ai/test` — ทดสอบการเชื่อมต่อกับ Provider จากฝั่ง Server
- `POST /v1/ai/generate` — ตรวจสอบโมเดล `:free`, จำกัด Rate limit (30 ครั้ง/นาที/IP) และส่งคำขอไปยัง AI Provider

# คู่มือการ Deploy Backend สำหรับ AI Council 4 (ฉบับมือใหม่ ทำผ่านเว็บเบราว์เซอร์ได้)

คู่มือนี้อธิบายวิธีนำโฟลเดอร์ `backend/` ขึ้นออนไลน์แบบ **ฟรี (Free Tier)** เพื่อให้แอป **AI Council 4** บน Android เรียกใช้งาน OpenRouter (เฉพาะโมเดล `:free`) ได้อย่างปลอดภัย โดย **ไม่เก็บ API Key ไว้ในตัวแอป (APK)**

---

## 1. บริการที่แนะนำ (ฟรี 100% ไม่บังคับผูกบัตร และไม่หักเงินอัตโนมัติ)

แนะนำให้ใช้ **Render (แผน Free)** เพราะ:
- ทำทั้งหมดผ่านเว็บเบราว์เซอร์ได้ (เปิดจากมือถือ Android หรือคอมพิวเตอร์ก็ได้)
- แผน **Free ($0/เดือน)** **ไม่ต้องกรอกบัตรเครดิต** และ **ไม่หักเงินอัตโนมัติ**
- ได้ลิงก์ `https://...` ทันทีที่ Deploy เสร็จ
- **ข้อควรทราบของแผนฟรี:** หากไม่มีใครใช้งานเกิน 15 นาที เซิร์ฟเวอร์จะพักตัวเอง (Sleep) ทำให้การเรียกครั้งแรกหลังพักอาจรอประมาณ **30–50 วินาที** จากนั้นจะตอบเร็วตามปกติ (ตัวแอปตั้งเวลารอไว้ให้ 75–85 วินาทีแล้ว)

> **ทางเลือกอื่น (หากต้องการ):** โฟลเดอร์นี้มี `Dockerfile` เตรียมไว้ให้แล้ว สามารถนำไปใช้กับ **Koyeb (Free)** หรือ **Google Cloud Run (Always Free Tier)** ได้เช่นกัน แต่บริการอย่าง Google Cloud Run จะขอให้ผูกบัญชีเรียกเก็บเงิน (Billing) ก่อนใช้งาน จึงแนะนำ **Render Free** สำหรับมือใหม่เพื่อความสบายใจว่าไม่เสียเงินแน่นอน

---

## 2. รายการไฟล์: อะไรจำเป็น vs อะไรไม่จำเป็น

### ไฟล์ที่ "จำเป็น" สำหรับ Backend (ในโฟลเดอร์ `backend/`)
1. `backend/server.js` — โค้ดเซิร์ฟเวอร์หลักที่รับคำขอจากแอป ตรวจสิทธิ์โมเดล `:free` และส่งต่อไป OpenRouter
2. `backend/package.json` — รายชื่อไลบรารีที่เซิร์ฟเวอร์ต้องใช้ (`express`, `helmet`) และคำสั่งเริ่มทำงาน
3. `backend/Dockerfile` — ไฟล์สำหรับสร้าง Container (จำเป็นหาก Deploy แบบ Docker หรือ Google Cloud Run; ส่วน Render แบบ Node ไม่ใช้ก็ได้)
4. `backend/.dockerignore` — ป้องกันไม่ให้ไฟล์ความลับหรือไฟล์คู่มือถูกส่งเข้าไปใน Container

### ไฟล์ที่ "ไม่จำเป็น" ต้อง Deploy ขึ้นเซิร์ฟเวอร์
1. `backend/DEPLOY.md` — คู่มือฉบับนี้ (ไว้อ่านเท่านั้น)
2. `backend/README.md` — สรุปข้อมูลทางเทคนิค
3. `backend/.env.example` — ตัวอย่างชื่อตัวแปร (**ห้ามใส่ Key จริงลงในไฟล์นี้**)
4. `backend/server.test.mjs` — ไฟล์ทดสอบอัตโนมัติสำหรับนักพัฒนา
5. **ไฟล์ฝั่ง Android ทั้งหมด** (`app/`, `gradle/`, `build.gradle.kts`, `settings.gradle.kts`, ฯลฯ) — ใช้สำหรับสร้างแอป Android เท่านั้น ไม่ต้องอัปโหลดขึ้น Render

---

## 3. Environment Variables (ค่าความลับที่ต้องตั้งบนเว็บ Render)

**กติกาสำคัญ:** ห้ามพิมพ์ API Key ลงในไฟล์โค้ดหรืออัปโหลดขึ้น GitHub เด็ดขาด ให้กรอกผ่านช่อง **Environment Variables** บนหน้าเว็บผู้ให้บริการเท่านั้น

| ชื่อตัวแปร (Key) | จำเป็นไหม? | ค่าที่ต้องใส่ (Value) | หมายเหตุ |
| :--- | :---: | :--- | :--- |
| `OPENROUTER_API_KEY` | **จำเป็น** | คีย์จากเว็บ [openrouter.ai/keys](https://openrouter.ai/keys) | เซิร์ฟเวอร์ตรวจสอบราคา `$0` จาก OpenRouter API จริงและบล็อกโมเดล Paid อัตโนมัติ |
| `OPENROUTER_FREE_MODEL` | ไม่บังคับ | เช่น `openrouter/free` หรือชื่อรุ่น `:free` | ใช้เปลี่ยนโมเดลฟรีตัวหลักบน Render ได้ทันทีโดยไม่ต้องแก้โค้ด |
| `PORT` | ไม่ต้องตั้งเอง | `8080` (ระบบ Cloud ตั้งให้เองอัตโนมัติ) | ปล่อยว่างได้บน Render / Cloud Run |
| `GEMINI_API_KEY` | ไม่บังคับ | คีย์จาก Google AI Studio (Free Tier) | ถ้าไม่ใส่ แอปจะปิด Gemini ให้อัตโนมัติ |
| `CLOUDFLARE_API_TOKEN` | ไม่บังคับ | API Token จาก Cloudflare (เทมเพลต Workers AI) | ต้องเปิดสิทธิ์ **Account > Workers AI > Read และ Edit** (ห้ามใช้ Global API Key) |
| `CLOUDFLARE_ACCOUNT_ID` | ไม่บังคับ | Account ID 32 ตัวอักษร (a-f, 0-9) ของ Cloudflare | ใช้คู่กับ `CLOUDFLARE_API_TOKEN` |
| `SAMBANOVA_API_KEY` | ไม่บังคับ | คีย์จาก SambaNova Cloud | ระบบเสริม (Optional) |

---

## 4. ขั้นตอนการ Deploy ทีละขั้น (ผ่านเว็บเบราว์เซอร์)

### ขั้นที่ 1: นำโค้ดขึ้น GitHub
1. สมัครหรือเข้าสู่ระบบเว็บ [github.com](https://github.com)
2. ในหน้า **Google AI Studio** กดส่งโปรเจกต์เข้า GitHub (หรือ Export เป็น ZIP แล้วอัปโหลดเข้า Repository ใหม่บน GitHub)
3. **ตรวจสอบความปลอดภัยก่อน Push:** ตรวจดูว่าไม่มีไฟล์ `.env` ที่มี Key จริงติดเข้าไปใน GitHub (ไฟล์ `.gitignore` ตั้งป้องกันไว้ให้แล้ว)

### ขั้นที่ 2: สร้างเซิร์ฟเวอร์ฟรีบน Render
1. เปิดเว็บ [render.com](https://render.com) แล้วกด **Get Started for Free** -> เลือกเข้าสู่ระบบด้วย **GitHub** (ไม่ต้องใส่บัตรเครดิต)
2. กดปุ่ม **New +** มุมขวาบน -> เลือก **Web Service**
3. เลือกชื่อ Repository ของโปรเจกต์ `AI Council 4` ที่เพิ่งอัปโหลดขึ้น GitHub แล้วกด **Connect**
4. ตั้งค่าในหน้าแบบฟอร์มตามนี้ (สำคัญมาก):
   - **Name:** ตั้งชื่ออะไรก็ได้ เช่น `ai-council-4-backend`
   - **Language / Runtime:** เลือก **Node** *(หรือเลือก Docker ก็ได้เพราะมี Dockerfile ให้แล้ว)*
   - **Root Directory:** พิมพ์คำว่า **`backend`** *(ห้ามลืม! เพราะโค้ดเซิร์ฟเวอร์อยู่ในโฟลเดอร์นี้)*
   - **Branch:** `main` (หรือสาขาหลักของคุณ)
   - **Build Command:** `npm install` *(หากเลือก Runtime เป็น Node)*
   - **Start Command:** `npm start` *(หากเลือก Runtime เป็น Node)*
   - **Instance Type:** เลื่อนลงมาเลือก **`Free ($0 / month)`** เท่านั้น!

### ขั้นที่ 3: ใส่ API Key อย่างปลอดภัย
1. เลื่อนลงไปที่หัวข้อ **Environment Variables** บนหน้าเดียวกัน
2. กด **+ Add Environment Variable**
   - ช่อง **KEY:** พิมพ์ `OPENROUTER_API_KEY`
   - ช่อง **VALUE:** วาง OpenRouter API Key ของคุณ (เช่น `sk-or-v1-...`)
3. *(ถ้าต้องการใช้แค่ OpenRouter ไม่ต้องเพิ่มตัวอื่น)*
4. เลื่อนลงไปด้านล่างแล้วกดปุ่ม **Deploy Web Service**

### ขั้นที่ 4: รอและตรวจสอบ Health Check
1. รอประมาณ 1–3 นาที จนแถบสถานะบนหน้าเว็บเปลี่ยนเป็นสีเขียวคำว่า **`Live`**
2. คัดลอกลิงก์ด้านบนซ้ายของหน้าจอ Render ซึ่งจะขึ้นต้นด้วย `https://` เช่น:
   `https://ai-council-4-backend.onrender.com`
3. เปิดแท็บใหม่ในเบราว์เซอร์ แล้วพิมพ์ลิงก์เดิมต่อท้ายด้วย `/health` เช่น:
   `https://ai-council-4-backend.onrender.com/health`
4. ถ้าสำเร็จ หน้าจอจะแสดงข้อความคล้ายแบบนี้ (และจะ**ไม่มี** API Key แสดงออกมา):
   ```json
   {"ok":true,"service":"ai-council-4-backend","status":"healthy","uptimeSeconds":12,"readyProvidersCount":1}
   ```

### ขั้นที่ 5: เชื่อมต่อกับแอป AI Council 4 บนมือถือ Android
1. เปิดแอป **AI Council 4** บน Android
2. แตะปุ่ม **ตั้งค่า (ไอคอนฟันเฟือง)** มุมขวาบน
3. ในกล่อง **HTTPS Backend Proxy** ช่อง **Backend HTTPS URL**:
   - วางลิงก์จาก Render (เฉพาะตัวหลัก ไม่ต้องใส่ `/health`) เช่น `https://ai-council-4-backend.onrender.com`
4. กดปุ่ม **บันทึก & เชื่อมต่อ**
5. ระบบจะแจ้งว่าเชื่อมต่อสำเร็จ และเปิดใช้งาน **OpenRouter (หลัก)** เป็นสถานะ **Free / พร้อมใช้งานบน Server (Secret)** ให้อัตโนมัติ (ส่วนผู้ให้บริการอื่นที่ไม่ได้ตั้ง Key บน Server จะปิดอยู่อย่างปลอดภัย)
6. กลับมาหน้าแรก พิมพ์คำถามแล้วกด **ส่ง** ได้เลย!

---

## 5. ข้อควรระวังด้านความปลอดภัย (สำคัญ)

- **ห้ามเปิดเผย API Key:** อย่าคัดลอก Key ไปวางในโค้ด, GitHub, ไฟล์ `.env.example`, หรือส่งให้ผู้อื่นดูในหน้า Log
- **ใช้เฉพาะ `https://`:** แอป Android ปฏิเสธการเชื่อมต่อ `http://` เพื่อป้องกันการดักฟังข้อมูล
- **ป้องกันบิลเรียกเก็บเงิน:**
  - บน OpenRouter แนะนำให้ตั้งค่า Credit Limit เป็น `$0` หรือไม่เติมเงินเข้าบัญชี เพื่อมั่นใจว่าเรียกได้เฉพาะโมเดล `:free` (แม้ Server จะบล็อกโมเดลที่ไม่มี `:free` ให้อัตโนมัติแล้วอีกชั้นหนึ่ง)
  - บน Render ใช้แผน **Free** เท่านั้น ไม่ต้องผูกบัตรเครดิต

---

## 6. แก้ปัญหาที่พบบ่อย

- **Build ล้มเหลวบน Render เพราะหา `package.json` ไม่เจอ:**
  ลืมกรอกช่อง **Root Directory** เป็น `backend` ให้เข้าไปแก้ที่เมนู **Settings -> Build & Deploy -> Root Directory = `backend`** แล้วกด **Manual Deploy**
- **แอปแจ้งว่า Timeout ในครั้งแรกที่กดส่ง:**
  เป็นเพราะ Render Free เพิ่งตื่นจากโหมด Sleep (ใช้เวลา ~30–50 วินาที) ให้ลองกด **ซิงค์** ในหน้า Settings หรือกดส่งคำถามซ้ำอีกครั้ง
- **ขึ้น Error HTTP 429 (Limit reached):**
  โควตาฟรีของ OpenRouter หรือ Backend Rate Limit (30 ครั้ง/นาที) เต็มชั่วคราว ให้รอ 1–2 นาที หรือเปลี่ยนโมเดล `:free` ตัวอื่นในหน้า Settings

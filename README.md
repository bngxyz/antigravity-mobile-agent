# Antigravity Mobile Agent

🇹🇭 [ภาษาไทย](#ภาษาไทย) · 🇬🇧 [English](#english)

[![Demo](docs/demo-preview.png)](docs/demo.mp4)

▶️ **Demo / คลิปตัวอย่าง:** [docs/demo.mp4](docs/demo.mp4) — สั่ง AI ให้เปิด Facebook พิมพ์ "สวัสดี" แล้วตั้งโพสต์เป็นส่วนตัว / ask the AI to open Facebook, type "สวัสดี" and set the post to private.

---

## ภาษาไทย

แอพแชทกับ **Antigravity** บน **Android** ที่คุยได้ตามปกติ และเมื่อสั่ง AI จะอ่านหน้าจอและควบคุมมือถือให้ (กด, กดค้าง, ปัด, พิมพ์, Back/Home, เปิดแอพ) โดยไม่ต้อง Root ผ่าน **AccessibilityService + Overlay**

ล็อกอินด้วย **Google เท่านั้น** (ไม่ต้องกรอก OAuth key) แล้วเรียกโมเดลผ่าน **Antigravity** โดยตรง

### วิธีใช้
1. Build แอพตามหัวข้อ "Build" ด้านล่าง แล้วติดตั้งลงมือถือ
2. เปิดแอพครั้งแรก → หน้าขอสิทธิ์ (Google, Accessibility, แสดงทับแอพอื่น, แจ้งเตือน) ให้ครบ
3. ครบแล้วเข้าหน้าแชทเอง → ไปที่ ⚙ ตั้งค่า เลือกโมเดล
4. พิมพ์คุยได้ตามปกติ หรือสั่งงาน เช่น "เปิด YouTube แล้วค้นหาเพลง lo-fi"

### ระหว่าง AI ควบคุมมือถือ
- มีข้อความเล็กๆ ข้างปุ่มหยุด/พัก บอกว่า AI กำลังคิดอะไร (และใน chat มีฟองกำลังคิด)
- มีไอคอนเมาส์เล็กๆ เลื่อนไปที่จุดที่ AI กำลังจะแตะ
- ตั้งค่า: โหมดสี (มืด/ดำสนิท/สว่าง), สีหลักของแอพ, เปิด/ปิดและเปลี่ยนสีไอคอนเมาส์

### Build
1. ต้องใช้ Android Studio (JDK 17+ / SDK 36)
2. สร้างไฟล์ `android-app/local.properties` (ไม่ถูก commit) แล้วใส่:
   ```properties
   sdk.dir=<path ของ Android SDK>
   GOOGLE_OAUTH_CLIENT_SECRET=<Google OAuth client secret ของคุณ>
   ```
   ถ้าไม่ใส่ `GOOGLE_OAUTH_CLIENT_SECRET` การ build จะ error ทันที
3. เปิด `android-app` ใน Android Studio หรือรัน `gradlew assembleDebug`

> ⚠️ ความลับ (secret) และไฟล์ APK ไม่ได้อยู่ใน repo นี้โดยตั้งใจ

### ข้อควรระวัง
แอพนี้ควบคุมมือถือแทนคุณ ตรวจสอบสิ่งที่ AI ทำเสมอ และอย่าให้ AI กรอกรหัสผ่าน/OTP หรือยืนยันการชำระเงินโดยไม่ถามคุณก่อน

---

## English

A chat app for **Android** that talks to **Antigravity**. In normal conversation it just chats; when you give it a task, the AI reads the screen and operates the phone for you (tap, long-press, swipe, type, Back/Home, launch apps) — **no root required**, using an **AccessibilityService + Overlay**.

Sign in with **Google only** (no OAuth key to paste); models are called through **Antigravity** directly.

### Usage
1. Build the app (see "Build" below) and install it on your phone.
2. On first launch, grant all permissions on the permissions screen (Google, Accessibility, Display over other apps, Notifications).
3. Once complete you land on the chat screen → open ⚙ Settings and pick a model.
4. Chat normally, or give a task such as "Open YouTube and search for lo-fi music".

### While the AI is controlling the phone
- A small label next to the stop/pause buttons shows what the AI is thinking (plus a "thinking" bubble in the chat).
- A small mouse cursor glides to the spot the AI is about to tap.
- Settings: color mode (dark / pure black / light), app accent color, toggle and recolor the cursor.

### Build
1. Requires Android Studio (JDK 17+ / SDK 36).
2. Create `android-app/local.properties` (git-ignored) containing:
   ```properties
   sdk.dir=<path to your Android SDK>
   GOOGLE_OAUTH_CLIENT_SECRET=<your Google OAuth client secret>
   ```
   The build fails immediately if `GOOGLE_OAUTH_CLIENT_SECRET` is missing.
3. Open `android-app` in Android Studio, or run `gradlew assembleDebug`.

> ⚠️ Secrets and APK files are intentionally **not** included in this repository.

### Safety
This app operates your phone on your behalf. Always review what the AI does, and never let it enter passwords/OTPs or confirm payments without asking you first.

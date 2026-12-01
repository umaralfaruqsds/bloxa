# BLOXA Studio AI helper (🤖 AI)

Creators type what they want ("rumah 2 lantai dengan tangga"); the AI answers with simple Studio parts that the creator
previews, places as one group, or saves to ⭐ Buatanku. Everything stays editable afterwards.

## How it works
```
Studio (Desktop app / Android app)
  └─▶ Desktop loopback api/ai  or  Android bridge → C++ op studio.ai
        └─▶ Edge Function studio-ai  (signed-in user's JWT, verify_jwt = true)
              ├─▶ public.consume_ai_credit(prompt)   active account · blocked-term filter · 20 requests/day
              └─▶ Claude Messages API (structured JSON output) → server-side validation → Studio
```
* The AI provider key lives **only** in the Edge Function secret `ANTHROPIC_API_KEY`. It is never in the apps, the
  repository or the database.
* Default model `claude-opus-5-5` (effort `medium`, server-side refusal fallback on). Change it without code changes
  with the optional secret `STUDIO_AI_MODEL` (for example `claude-haiku-5-5` is much cheaper; check
  https://www.anthropic.com/pricing).
* The reply is validated again on the server: only allowed part types and materials, numbers clamped, at most 150
  parts. Prompts go through BLOXA's blocked-term filter, and the model is told to refuse anything unsuitable for
  children.
* Prompts are sent to Anthropic for processing; players see this note in the AI window.
* Files: `backend/supabase/functions/studio-ai/index.ts`, `backend/supabase/migrations/20261201000200_studio_ai_quota.sql`.

## Turning it on (for the project owner / a parent — needs an adult account)
1. Create an Anthropic account and an API key at https://console.anthropic.com (add billing and, ideally, a monthly
   spend limit there).
2. Open the Supabase dashboard → project **BLOXA** → **Edge Functions** → **Secrets** (or *Project Settings → Edge
   Functions*), add a secret named `ANTHROPIC_API_KEY` with the key as its value, and save.
   (CLI alternative: `supabase secrets set ANTHROPIC_API_KEY=sk-ant-...`.)
3. Done — no app update needed. Until the secret exists, the 🤖 AI window shows "AI BLOXA Studio belum diaktifkan".

### Langkah singkat (Bahasa Indonesia)
1. Orang tua membuat akun dan **API key** di https://console.anthropic.com (isi pembayaran, sebaiknya pasang batas
   biaya bulanan).
2. Buka dashboard Supabase → proyek **BLOXA** → **Edge Functions** → **Secrets** → tambahkan `ANTHROPIC_API_KEY`
   berisi API key tadi → simpan.
3. Selesai. Tombol 🤖 AI di BLOXA Studio langsung bisa dipakai (maks. 20 permintaan per akun per hari).

Jangan pernah menaruh API key di kode, chat, atau aplikasi — hanya di Secrets Supabase.

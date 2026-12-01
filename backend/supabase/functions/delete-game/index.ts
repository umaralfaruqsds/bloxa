// BLOXA — delete-game Edge Function
//
// Deletes one of the signed-in creator's games and its files.
// 1. public.delete_game(game_id, confirm_title) runs AS THE USER (owner/admin checks, typed-title confirmation,
//    open-report and moderation rules; the row and everything that references it is deleted).
// 2. Only after that succeeded, the game's Storage folders (game-packages/<id>/, game-media/<id>/) are emptied with
//    the service role (locked packages cannot be deleted by players, and Storage files cannot be removed from SQL).
// Body:   {"game_id": "<uuid>", "confirm_title": "<exact game title>"}
// Reply:  {"deleted": true, "game_id": "...", "title": "...", "files_removed": n}
// Errors: PostgREST-style {"code":"P0001","message":"<BLOXA error code>","details":"<player-facing text>"}.
import { createClient } from "jsr:@supabase/supabase-js@2";

const UUID = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/;

function reply(status: number, body: unknown): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}
const fail = (status: number, code: string, details: string) => reply(status, { code: "P0001", message: code, details });

async function emptyFolder(admin: ReturnType<typeof createClient>, bucket: string, folder: string): Promise<number> {
  let removed = 0;
  for (let round = 0; round < 20; round++) {
    const { data, error } = await admin.storage.from(bucket).list(folder, { limit: 100 });
    if (error || !data || data.length === 0) break;
    const paths = data.filter((f) => f.name).map((f) => `${folder}/${f.name}`);
    if (paths.length === 0) break;
    const res = await admin.storage.from(bucket).remove(paths);
    if (res.error) { console.error(`remove ${bucket}/${folder}`, res.error.message); break; }
    removed += paths.length;
    if (data.length < 100) break;
  }
  return removed;
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return fail(405, "VALIDATION_FAILED", "Use POST.");
  const auth = req.headers.get("Authorization") ?? "";
  if (!auth.startsWith("Bearer ")) return fail(401, "UNAUTHORIZED", "Masuk ke akun BLOXA dulu.");

  let gameId = "", confirmTitle = "";
  try {
    const body = await req.json();
    gameId = typeof body?.game_id === "string" ? body.game_id.toLowerCase() : "";
    confirmTitle = typeof body?.confirm_title === "string" ? body.confirm_title : "";
  } catch {
    return fail(400, "VALIDATION_FAILED", "Permintaan tidak valid.");
  }
  if (!UUID.test(gameId)) return fail(400, "VALIDATION_FAILED", "Game tidak valid.");

  const url = Deno.env.get("SUPABASE_URL")!;
  const asUser = createClient(url, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: auth } },
    auth: { persistSession: false },
  });
  const del = await asUser.rpc("delete_game", { p_game_id: gameId, p_confirm_title: confirmTitle });
  if (del.error) {
    const code = typeof del.error.message === "string" && /^[A-Z_]{3,40}$/.test(del.error.message) ? del.error.message : "SERVER_ERROR";
    const status = code === "NOT_FOUND" ? 404 : code === "FORBIDDEN" ? 403 : code === "RATE_LIMITED" ? 429
      : code === "UNAUTHORIZED" || code === "SESSION_EXPIRED" ? 401 : code === "SERVER_ERROR" ? 500 : 400;
    return fail(status, code, del.error.details || "Game tidak bisa dihapus.");
  }

  // The game row is gone; now clean up its files (best effort — the game is already deleted either way).
  let filesRemoved = 0;
  const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") ?? "";
  if (serviceKey) {
    const admin = createClient(url, serviceKey, { auth: { persistSession: false } });
    for (const bucket of ["game-packages", "game-media"]) {
      try { filesRemoved += await emptyFolder(admin, bucket, gameId); } catch (e) { console.error(bucket, e); }
    }
  } else {
    console.error("SUPABASE_SERVICE_ROLE_KEY missing: files of deleted game", gameId, "were not removed");
  }
  return reply(200, { deleted: true, game_id: gameId, title: del.data?.title ?? null, files_removed: filesRemoved });
});

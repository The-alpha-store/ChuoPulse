// Each person saves their OWN AI key here.
//   POST { action: 'status' }                              -> is a key saved, which provider, last characters
//   POST { action: 'save', provider, model?, key }         -> the key is tested with the provider, then stored ENCRYPTED
//   POST { action: 'remove' }                              -> deletes it
// The key is never returned. Only the Edge Functions that call the AI can read it.
import { createClient } from 'https://esm.sh/@supabase/supabase-js@2'
import { callModel, providerErrorResponse, ProviderError } from '../_shared/ai_provider.ts'
import { DEFAULT_MODELS, PROVIDERS, sealKey } from '../_shared/ai_key.ts'

const cors = {
  'Access-Control-Allow-Origin': '*',
  'Access-Control-Allow-Headers': 'authorization, apikey, content-type, x-client-info',
  'Access-Control-Allow-Methods': 'POST, OPTIONS',
}
const json = (status: number, body: unknown) => new Response(JSON.stringify(body), {
  status, headers: { ...cors, 'Content-Type': 'application/json' },
})

Deno.serve(async (req) => {
  if (req.method === 'OPTIONS') return new Response('ok', { headers: cors })
  if (req.method !== 'POST') return json(405, { error: 'method_not_allowed' })

  const url = Deno.env.get('SUPABASE_URL')
  const anon = Deno.env.get('SUPABASE_ANON_KEY')
  const service = Deno.env.get('SUPABASE_SERVICE_ROLE_KEY')
  if (!url || !anon || !service) return json(500, { error: 'server_not_configured' })

  const authHeader = req.headers.get('Authorization') ?? ''
  if (!authHeader.startsWith('Bearer ')) return json(401, { error: 'missing_bearer_token' })
  if (Number(req.headers.get('content-length') ?? '0') > 8_000) return json(413, { error: 'too_large' })
  const token = authHeader.slice(7)
  const userClient = createClient(url, anon, {
    global: { headers: { Authorization: `Bearer ${token}` } },
    auth: { persistSession: false, autoRefreshToken: false },
  })
  const { data: me, error: meError } = await userClient.auth.getUser(token)
  if (meError || !me.user) return json(401, { error: 'invalid_session' })

  const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } })
  const { data: profile } = await admin.from('profiles').select('status').eq('id', me.user.id).maybeSingle()
  if (!profile || profile.status !== 'approved') return json(403, { error: 'not_authorized' })

  let i: Record<string, unknown>
  try { i = await req.json() } catch { return json(400, { error: 'invalid_json' }) }
  const action = typeof i.action === 'string' ? i.action : 'status'

  const status = async () => {
    const { data: mine } = await admin.from('user_ai_keys').select('provider, model, key_hint').eq('user_id', me.user.id).maybeSingle()
    const { data: cfg } = await admin.from('ai_settings').select('api_key, enabled').eq('id', 1).maybeSingle()
    const shared = !!((cfg?.api_key as string | undefined)?.trim() || Deno.env.get('AI_API_KEY') || Deno.env.get('GEMINI_API_KEY'))
    return {
      ok: true,
      has_key: !!mine,
      provider: mine?.provider ?? '',
      model: mine?.model ?? '',
      hint: mine?.key_hint ?? '',
      shared_available: shared && cfg?.enabled !== false,
      ai_disabled: cfg?.enabled === false,
      default_models: DEFAULT_MODELS,
    }
  }

  if (action === 'status') return json(200, await status())

  if (action === 'remove') {
    await admin.from('user_ai_keys').delete().eq('user_id', me.user.id)
    return json(200, await status())
  }

  if (action === 'save') {
    const provider = String(i.provider ?? '').toLowerCase()
    if (!(PROVIDERS as readonly string[]).includes(provider)) return json(400, { error: 'unknown_provider' })
    const key = String(i.key ?? '').trim()
    if (key.length < 16 || key.length > 400 || /\s/.test(key)) return json(400, { error: 'key_format' })
    const model = String(i.model ?? '').trim().slice(0, 80)

    // Test the key with the provider before keeping it, so a typo is caught here and not in the middle of a lesson.
    try {
      await callModel({
        provider, key, model: model || DEFAULT_MODELS[provider], prompt: 'Reply ONLY with the JSON {"ok": true}.',
        text: 'ping', maxTokens: 400,
      })
    } catch (e) {
      // A reply that is not JSON still proves the key works; only provider errors reject it.
      if (e instanceof ProviderError) {
        const failure = providerErrorResponse(e)
        return json(failure.status, { error: failure.error })
      }
    }

    const { error } = await admin.from('user_ai_keys').upsert({
      user_id: me.user.id, provider, model, api_key: await sealKey(key, service),
      key_hint: key.slice(-4), updated_at: new Date().toISOString(),
    })
    if (error) return json(500, { error: 'save_failed' })
    return json(200, await status())
  }

  return json(400, { error: 'unknown_action' })
})

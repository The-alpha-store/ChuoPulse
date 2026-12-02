// A person's own AI key: encrypted before it is stored, decrypted only here, inside the Edge Functions.
// The encryption key is derived from the project's service-role key, so a copy of the database alone is useless.
// (If that key is ever rotated, saved AI keys can no longer be read and people just save theirs again.)
import type { SupabaseClient } from 'https://esm.sh/@supabase/supabase-js@2'

export const PROVIDERS = ['gemini', 'anthropic', 'openai', 'groq', 'openrouter'] as const
export type Provider = typeof PROVIDERS[number]

export const DEFAULT_MODELS: Record<string, string> = {
  gemini: 'gemini-2.5-flash',
  anthropic: 'claude-haiku-5-5',
  openai: 'gpt-4o-mini',
  groq: 'llama-3.3-70b-versatile',
  openrouter: 'openai/gpt-4o-mini',
}

const enc = new TextEncoder()
const dec = new TextDecoder()

async function aesKey(service: string): Promise<CryptoKey> {
  const digest = await crypto.subtle.digest('SHA-256', enc.encode('chuopulse-ai-key:' + service))
  return crypto.subtle.importKey('raw', digest, 'AES-GCM', false, ['encrypt', 'decrypt'])
}
const b64 = (u: Uint8Array) => btoa(String.fromCharCode(...u))
const unb64 = (s: string) => Uint8Array.from(atob(s), (c) => c.charCodeAt(0))

export async function sealKey(plain: string, service: string): Promise<string> {
  const iv = crypto.getRandomValues(new Uint8Array(12))
  const ct = new Uint8Array(await crypto.subtle.encrypt({ name: 'AES-GCM', iv }, await aesKey(service), enc.encode(plain)))
  return `v1:${b64(iv)}:${b64(ct)}`
}

export async function openKey(sealed: string, service: string): Promise<string> {
  const [v, iv, ct] = sealed.split(':')
  if (v !== 'v1' || !iv || !ct) throw new Error('bad_key_format')
  const pt = await crypto.subtle.decrypt({ name: 'AES-GCM', iv: unb64(iv) }, await aesKey(service), unb64(ct))
  return dec.decode(pt)
}

export interface ResolvedKey { key: string; provider: string; model: string; own: boolean }

/**
 * Which key to use for this person: their own first; otherwise the shared key the app manager
 * (or the project secrets) may have set. Returns { error } when AI cannot be used.
 */
export async function resolveAiKey(admin: SupabaseClient, userId: string, service: string): Promise<ResolvedKey | { error: string }> {
  const { data: cfg } = await admin.from('ai_settings').select('provider, model, api_key, enabled').eq('id', 1).maybeSingle()
  if (cfg && cfg.enabled === false) return { error: 'ai_disabled' }

  const { data: mine } = await admin.from('user_ai_keys').select('provider, model, api_key').eq('user_id', userId).maybeSingle()
  if (mine?.api_key) {
    try {
      const key = await openKey(String(mine.api_key), service)
      const provider = String(mine.provider)
      return { key, provider, model: String(mine.model ?? '').trim() || DEFAULT_MODELS[provider] || '', own: true }
    } catch {
      return { error: 'ai_key_unreadable' }
    }
  }

  const shared = (cfg?.api_key as string | undefined)?.trim() || Deno.env.get('AI_API_KEY') || Deno.env.get('GEMINI_API_KEY') || ''
  if (!shared) return { error: 'ai_not_configured' }
  const provider = ((cfg?.provider as string | undefined) ?? Deno.env.get('AI_PROVIDER') ?? 'gemini').toLowerCase()
  const model = ((cfg?.model as string | undefined) ?? '').trim() || Deno.env.get('AI_MODEL') || DEFAULT_MODELS[provider] || DEFAULT_MODELS.gemini
  return { key: shared, provider, model, own: false }
}

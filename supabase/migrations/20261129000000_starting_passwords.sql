-- Starting passwords.
-- When an administrator (or the app manager) creates an account, or resets a password, that password is only a STARTING
-- password. The person must choose their own the first time they sign in.
--
--  * profiles.must_change_password marks such accounts.
--  * While it is set, the database treats the account as not active: is_active / is_student / is_lecturer / is_admin are
--    false, so the starting password opens nothing except the "choose your own password" step.
--  * password_starts remembers the hash of the starting password (nobody can read this table, not even the person).
--    complete_password_change() only clears the mark when the stored hash has really changed.

alter table public.profiles add column if not exists must_change_password boolean not null default false;

create table if not exists public.password_starts (
  user_id   uuid primary key references auth.users (id) on delete cascade,
  issued_at timestamptz not null default now(),
  hash      text not null
);
alter table public.password_starts enable row level security;
revoke all on public.password_starts from public, anon, authenticated;

-- Called by the Edge Functions (service role) right after they set a password for someone else.
create or replace function public.mark_starting_password(p_user uuid)
returns void language plpgsql security definer set search_path = public as $$
declare v_hash text;
begin
  select encrypted_password into v_hash from auth.users where id = p_user;
  if v_hash is null then raise exception 'unknown_user' using errcode = 'P0001'; end if;
  insert into public.password_starts (user_id, hash) values (p_user, v_hash)
    on conflict (user_id) do update set hash = excluded.hash, issued_at = now();
  perform set_config('app.internal', '1', true);
  update public.profiles set must_change_password = true where id = p_user;
end $$;
revoke all on function public.mark_starting_password(uuid) from public, anon, authenticated;
grant execute on function public.mark_starting_password(uuid) to service_role;

-- Called by the person after they set their own password.
create or replace function public.complete_password_change()
returns void language plpgsql security definer set search_path = public as $$
declare v_start text; v_now text;
begin
  if auth.uid() is null then raise exception 'not_allowed' using errcode = '42501'; end if;
  select hash into v_start from public.password_starts where user_id = auth.uid();
  if v_start is not null then
    select encrypted_password into v_now from auth.users where id = auth.uid();
    if v_now is not distinct from v_start then raise exception 'password_not_changed' using errcode = 'P0001'; end if;
    delete from public.password_starts where user_id = auth.uid();
  end if;
  perform set_config('app.internal', '1', true);
  update public.profiles set must_change_password = false where id = auth.uid();
end $$;
revoke all on function public.complete_password_change() from public, anon;
grant execute on function public.complete_password_change() to authenticated;

-- ---------- Until the password is changed, the account is not active -----------------------------
create or replace function public.is_active()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.profiles p join public.universities u on u.id = p.university_id
                 where p.id = auth.uid() and p.status = 'approved' and not p.must_change_password
                   and (u.is_platform or not u.under_maintenance))
$$;

create or replace function public.is_student()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.profiles p join public.universities u on u.id = p.university_id
                 where p.id = auth.uid() and p.status = 'approved' and p.role = 'student' and not p.must_change_password
                   and (u.is_platform or not u.under_maintenance))
$$;

create or replace function public.is_lecturer()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.profiles p join public.universities u on u.id = p.university_id
                 where p.id = auth.uid() and p.status = 'approved' and p.role = 'lecturer' and not p.must_change_password
                   and (u.is_platform or not u.under_maintenance))
$$;

create or replace function public.is_admin()
returns boolean language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.profiles p join public.universities u on u.id = p.university_id
                 where p.id = auth.uid() and p.status = 'approved' and p.role = 'admin' and not p.must_change_password
                   and (u.is_platform or not u.under_maintenance))
     and (public.setting_text('require_admin_mfa', 'true') <> 'true'
          or coalesce(auth.jwt() ->> 'aal', '') = 'aal2')
$$;

-- ---------- Nobody can clear the mark on themselves with a direct update -------------------------
-- Same protection as before, plus must_change_password. Only complete_password_change() (which verifies the change)
-- and mark_starting_password() (service role) may touch it.
create or replace function public.protect_profile_columns()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is not null and not public.is_internal() and not public.is_admin() then
    if new.id is distinct from old.id
       or new.email is distinct from old.email
       or new.email_verified is distinct from old.email_verified
       or new.university_id is distinct from old.university_id
       or new.is_platform_admin is distinct from old.is_platform_admin
       or new.role is distinct from old.role
       or new.requested_role is distinct from old.requested_role
       or new.status is distinct from old.status
       or new.student_number is distinct from old.student_number
       or new.staff_number is distinct from old.staff_number
       or new.programme_id is distinct from old.programme_id
       or new.cohort is distinct from old.cohort
       or new.approved_by is distinct from old.approved_by
       or new.approved_at is distinct from old.approved_at
       or new.suspended_from is distinct from old.suspended_from
       or new.must_change_password is distinct from old.must_change_password then
      raise exception 'not_allowed: only the registry can change this' using errcode = '42501';
    end if;
  end if;
  return new;
end $$;

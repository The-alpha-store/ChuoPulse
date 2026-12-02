-- 1) Assignment files: a lecturer's (or class representative's) attached brief now really reaches the students.
-- 2) Each person's own AI key, stored encrypted and readable only by the Edge Functions.

-- ============================== 1. Assignment files ==============================================
alter table public.deadlines add column if not exists attachment_path text;
alter table public.deadlines add column if not exists attachment_name text;
alter table public.deadlines add column if not exists attachment_size bigint;
grant update (title, instructions, due_at, accepted_formats, approval, attachment_path, attachment_name, attachment_size)
  on public.deadlines to authenticated;

-- The file must sit in the uploader's own folder: assignments/<uploader uid>/<file>.
create or replace function public.deadlines_check_file()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if new.attachment_path is not null and auth.uid() is not null and not public.is_internal()
     and (tg_op = 'INSERT' or new.attachment_path is distinct from old.attachment_path) then
    if split_part(new.attachment_path, '/', 1) <> auth.uid()::text then
      raise exception 'bad_storage_path' using errcode = 'P0001';
    end if;
  end if;
  return new;
end $$;
drop trigger if exists deadlines_check_file_bi on public.deadlines;
create trigger deadlines_check_file_bi before insert or update of attachment_path on public.deadlines
  for each row execute function public.deadlines_check_file();

insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types) values
  ('assignments', 'assignments', false, 26214400, array[
     'application/pdf', 'image/jpeg', 'image/png', 'text/plain', 'text/csv', 'application/zip',
     'application/msword', 'application/vnd.ms-powerpoint', 'application/vnd.ms-excel',
     'application/vnd.openxmlformats-officedocument.wordprocessingml.document',
     'application/vnd.openxmlformats-officedocument.presentationml.presentation',
     'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet'])
on conflict (id) do update set
  public = false,
  file_size_limit = excluded.file_size_limit,
  allowed_mime_types = excluded.allowed_mime_types;

drop policy if exists cc_asg_obj_read   on storage.objects;
drop policy if exists cc_asg_obj_insert on storage.objects;
drop policy if exists cc_asg_obj_delete on storage.objects;

-- Anyone who can see the assignment (row-level security of public.deadlines decides) can open its file.
create policy cc_asg_obj_read on storage.objects for select to authenticated
  using (bucket_id = 'assignments' and (
           (storage.foldername(name))[1] = auth.uid()::text
        or exists (select 1 from public.deadlines d where d.attachment_path = objects.name)));
create policy cc_asg_obj_insert on storage.objects for insert to authenticated
  with check (bucket_id = 'assignments'
              and (public.is_admin() or public.is_lecturer() or public.is_class_rep())
              and (storage.foldername(name))[1] = auth.uid()::text);
create policy cc_asg_obj_delete on storage.objects for delete to authenticated
  using (bucket_id = 'assignments'
         and ((storage.foldername(name))[1] = auth.uid()::text
              or (public.is_admin() and exists (select 1 from public.deadlines d where d.attachment_path = objects.name))));

-- Files of deleted or replaced assignments are queued for removal like every other bucket.
drop trigger if exists deadlines_queue_files on public.deadlines;
create trigger deadlines_queue_files after delete on public.deadlines
  for each row execute function public.queue_storage_delete('assignments');

create or replace function public.queue_replaced_assignment_file()
returns trigger language plpgsql security definer set search_path = public as $$
begin
  if old.attachment_path is not null and old.attachment_path is distinct from new.attachment_path then
    insert into public.storage_cleanup_queue (bucket, path, reason) values ('assignments', old.attachment_path, 'attachment_replaced')
    on conflict (bucket, path) do nothing;
  end if;
  return new;
end $$;
drop trigger if exists deadlines_queue_replaced on public.deadlines;
create trigger deadlines_queue_replaced after update of attachment_path on public.deadlines
  for each row execute function public.queue_replaced_assignment_file();

-- The optional orphan sweep (off by default) now knows the new bucket too.
create or replace function public.storage_enqueue_orphans(p_older_than interval default interval '24 hours')
returns int language plpgsql security definer set search_path = public as $$
declare v int := 0;
begin
  if public.setting_text('orphan_sweep', 'off') <> 'on' then return 0; end if;
  insert into public.storage_cleanup_queue (bucket, path, reason)
  select o.bucket_id, o.name, 'orphan' from storage.objects o
   where o.bucket_id in ('materials', 'submissions', 'announcements', 'assignments')
     and o.created_at < now() - p_older_than
     and not exists (select 1 from public.study_materials m where o.bucket_id = 'materials'     and m.storage_path = o.name)
     and not exists (select 1 from public.submissions s     where o.bucket_id = 'submissions'   and s.storage_path = o.name)
     and not exists (select 1 from public.announcements a   where o.bucket_id = 'announcements' and a.attachment_path = o.name)
     and not exists (select 1 from public.deadlines d       where o.bucket_id = 'assignments'   and d.attachment_path = o.name)
  on conflict (bucket, path) do nothing;
  get diagnostics v = row_count;
  return v;
end $$;

-- ============================== 2. Each person's own AI key ======================================
-- The key is encrypted by the Edge Function before it is stored and is never sent back to any app.
-- Row-level security is ON with NO policy: no signed-in user can read this table.
create table if not exists public.user_ai_keys (
  user_id    uuid primary key references auth.users (id) on delete cascade,
  provider   text not null check (provider in ('gemini', 'anthropic', 'openai', 'groq', 'openrouter')),
  model      text not null default '',
  api_key    text not null check (length(api_key) between 16 and 1000),
  key_hint   text not null default '',
  updated_at timestamptz not null default now()
);
alter table public.user_ai_keys enable row level security;
revoke all on public.user_ai_keys from public, anon, authenticated;

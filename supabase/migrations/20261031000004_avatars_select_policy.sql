-- Замена аватара (upsert) требует права читать свой файл: без него Storage отвечает 400.
-- Чтение по публичной ссылке работает и так — бакет публичный.
drop policy if exists "avatars: read own" on storage.objects;
create policy "avatars: read own" on storage.objects
    for select to authenticated
    using (bucket_id = 'avatars' and (storage.foldername(name))[1] = (select auth.uid())::text);

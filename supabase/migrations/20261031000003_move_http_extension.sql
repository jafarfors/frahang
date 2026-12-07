-- Функции расширения http принадлежат supabase_admin, поэтому REVOKE из 000002 на них не действует,
-- и их по-прежнему можно вызвать через /rest/v1/rpc/http_get с публичным ключом.
-- Решение, рекомендованное Supabase: перенести расширение в схему extensions,
-- которую API не публикует. Ваши функции translate_* продолжат работать из SQL Editor:
-- схема extensions уже есть в search_path роли postgres.
drop extension if exists http;
create extension if not exists http with schema extensions;

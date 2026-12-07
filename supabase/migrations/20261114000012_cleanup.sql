-- Уборка после проверки безопасности (2026-11-13).
--
-- 1. Старые функции перевода и транслитерации. Приложение и программы их не вызывают.
--    В translate_batch_text был записан ключ Yandex Cloud (автор его уже отозвал): функция удаляется вместе с ним.
-- 2. Ненужные старые таблицы: пустые копии, дубликат словаря, промежуточная таблица загрузки транскрипции,
--    очередь старого переводчика и резервные копии прошлых загрузок (откатывать к ним уже нельзя:
--    после них словарь много раз правился). Остаётся dictionary_backup_before_cleanup: по ней ещё нужно
--    сверить словарь (пропала часть базовых слов, например کتاب). Удалить её можно после этой сверки.
-- 3. Индексы: недостающие для внешних ключей и неиспользуемые в словаре (поиск идёт на телефоне).
--    idx_persian_fa и idx_persian_la остаются: по ним сервер ищет дубликаты.
--
-- Удаление таблиц необратимо. Безопасно применять повторно.

-- ── 1. Функции ──────────────────────────────────────────────────────────────
drop function if exists public.translate_batch_text(text[]);
drop function if exists public.translate_batch(integer);
drop function if exists public.safe_translate_batch(integer);
drop function if exists public.fill_transliterations();
drop function if exists public.fix_transliteration(text);
drop function if exists public.transliterate_word(text);
drop function if exists public.search_dictionary_complete(text);
drop function if exists public.search_dictionary_full(text);

-- ── 2. Таблицы ──────────────────────────────────────────────────────────────
drop table if exists public.dictionary_backup;
drop table if exists public.dictionary_backup2;
drop table if exists public.dictionary_duplicate;
drop table if exists public.dictionary_transcription_new;
drop table if exists public.translation_queue;
drop table if exists public.dictionary_backup_transliteration;
drop table if exists public.dictionary_backup_transcription;
drop table if exists public.dictionary_backup_enrich;
drop table if exists public.dictionary_backup_examples;

-- ── 3. Индексы ──────────────────────────────────────────────────────────────
create index if not exists action_log_actor_idx on public.action_log (actor);
create index if not exists action_log_subject_user_idx on public.action_log (subject_user);
create index if not exists leaderboard_user_idx on public.leaderboard (user_id);
create index if not exists user_roles_granted_by_idx on public.user_roles (granted_by);

drop index if exists public.idx_english;
drop index if exists public.idx_russian;
drop index if exists public.idx_synonyms_per_fa;
drop index if exists public.idx_synonyms_per_la;

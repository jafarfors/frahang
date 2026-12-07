-- Удаление аккаунта по просьбе пользователя (Google Play требует, чтобы это можно было сделать в приложении).
--
-- public.delete_my_account(): пользователь удаляет только себя. Удаляется строка auth.users, а вместе с ней
-- (по внешним ключам on delete cascade) профиль, избранное, роль, очередь обращений, история отправок, баллы,
-- место в рейтинге, отметки «слово верное», уведомления, заявка на роль и счётчик действий.
-- В журнале action_log ссылки на пользователя становятся пустыми, остаётся запись «аккаунт удалён».
-- Слова, которые владелец уже принял в словарь, остаются: в словаре нет имени автора.
-- Файл фото из Storage приложение удаляет само перед вызовом (SQL-удаление из storage.objects Supabase не советует).
--
-- Безопасно применять повторно. Нужны миграции 000007–000010.

create or replace function public.delete_my_account()
returns jsonb language plpgsql security definer set search_path = '' as $$
declare
    uid uuid := private.require_user();
begin
    perform private.log(null, 'user', 'delete_account', null, null, 'аккаунт удалён по просьбе пользователя');
    delete from public.leaderboard where user_id = uid;
    delete from auth.users where id = uid;
    return jsonb_build_object('ok', true);
end;
$$;

revoke all on function public.delete_my_account() from public, anon;
grant execute on function public.delete_my_account() to authenticated;

-- Таджикское написание и немецкий перевод. Новые столбцы пусты, таблица не переписывается.
alter table public.dictionary
    add column if not exists persian_tg text,
    add column if not exists synonyms_per_tg text[],
    add column if not exists synonyms_non_persian_tg text[],
    add column if not exists examples_per_tg text[],
    add column if not exists german text,
    add column if not exists synonyms_de text[];

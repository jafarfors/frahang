#!/usr/bin/env python3
"""Собирает транскрипцию сочетания из слов: изафет, слитное написание, глаголы отдельно."""
import os, re
HERE = os.path.dirname(os.path.abspath(__file__))
split = lambda s: [t for t in re.split(r"[\s‌‍]+", s or "") if t]

def load_lexicon():
    lex = {}
    for line in open(f"{HERE}/lexicon.tsv", encoding="utf-8"):
        if line.strip():
            p = line.rstrip("\n").split("\t")
            lex[p[0]] = p[1]
    return lex

# Вторая часть сложного слова: пишется слитно с предыдущим
SUFFIX = set("púš gar šénâsí šénâs pazir pazirí dâr dârí xâr xârí vâr kâr kârí xéz zadá šudá našudá andâz âméz angéz "
             "gusârí xâní parast parastí sâz sâzí rézí réz tarâší gir girí kuší káš káší zâí ârâí âvar gušâ jân dâru "
             "ranjí réxtá nâmá xâná gâh dân šâná lébâs huší subât niyâz "
             "nâpazir nâpazirí mânand kardaní šudaní našudaní namâ zâ âvar âvarí bar bâz bâzí bandí band "
             "négâr négârí návis návisí pazir sanj sanjí parvar parvarí xúr xúrí duz dúzí furúš furúší "
             "šékan šékaní zan zaní bâf bâfí gardân kún kun néšin néšiní navâz navâzí talab talabí jú júí gú gúí gúy "
             "bardâr bardârí paz pazí pâš pâší biní baxš baxší xâh xâhí andéš andéší rang dúst dústí súz súzí "
             "fahm šékâf ribâ rú rúí sarâ sarâí šudagí šudágí dârân farsâ pardâz pardâzí nigâr âmúz rasân rasâní "
             "mândagí kaš gusâr xândá guzâr guzârí hâ zâr zadagí zadágí kúb afzâr pézéšk xú xúí darmâní kâví dahí âlud âlât nakardaní mând tarin čí fâm kuní navis navisí garâ garâí garây rân râní bân šumâr navard séfat séfatí šákl zâdá dâní dúz xân âvéz raftá xúrdá xúrdágí parrâní pazir báhâ pišá paydâ páymâ páymâí".split())
# Корень глагола в сложном слове звучит иначе, чем отдельное слово
STEM = {"báyn": "bin", "jáv": "jú"}
# Первая часть сложного прилагательного: слитно и без изафета
FIRST_JOIN = set("sabuk sust réz dárâz zud ‘âlí nim bâz pas péš tund qaví râst nâxuš a‘lâ báland pâk tamâm".split())
# Наречия и частицы: отдельно и без изафета
NO_EZAFE = set("bésyâr xélí yâ yákbâr kâmél saxt digar ast budan báham ham".split())
# Первая часть сложного слова: пишется слитно со следующим
PREFIX = set("tak čand hazâr bé nâ kam ham xuš pur čâr du sé darham ğáyr yák šáš panj čahâr haft hašt dah".split())
# Предлоги и союзы: отдельно и без изафета
PREP = set("az bá bâ dar bar tâ va ké in ân har".split())
# Слова, которые уже оканчиваются на показатель изафета
READY = ("âí",)

# Не глаголы, хотя оканчиваются на -dan, -tan
NOT_VERB = set("gardan badan ma‘dan vatan lâdan xéštan kávdan čudan ‘adan sadan mutantan nésbatan mujaddadan muvaqqatan šadidan ğaflatan ba‘dan jasâratan".split())

# Слова, склеенные с و в арабице (چاق وچله), хотя сами они есть в словаре
GLUED = set("وغریب وکمال وصدا وتاب وچله وخروش وبرهمی ونرم ونسب وجدل وفاسد وواج وهوا وترتیب وشل وتار وانتقال وخیز وپا ومحکم ورو وبرگ وبرهم وبرق".split())

def pair_tokens(toks, lex):
    """Отделяет و от второго слова пары: [چاق, وچله] → [چاق, و, چله]."""
    out = []
    for n, t in enumerate(toks):
        if n and t.startswith("و") and len(t) > 2 and t[1:] in lex and (t in GLUED or t not in lex):
            out += ["و", t[1:]]
        else:
            out.append(t)
    return out

def link(t):
    """Соединитель пары с و: после гласной -vu, после согласной -u."""
    return t + ("-vu" if t[-1] in "aâáeéiíuú" else "-u")

def is_verb(t):
    return t.endswith(("dan", "tan")) and len(t) > 4 and t not in NOT_VERB

def ezafe(t):
    return t if t.endswith(READY) else t + "é"

def compose(tokens):
    """tokens: латиница по словам. Возвращает строку."""
    tail = []
    while len(tokens) > 1 and is_verb(tokens[-1]):
        tail.insert(0, tokens[-1]); tokens = tokens[:-1]
    out, pair = [], False
    for t in tokens:
        if not out:
            out.append(t); continue
        prev = out[-1]
        if t == "va":                       # пара с و: âb-u havâ, tirá-vu târ
            pair = True; continue
        if pair:
            out[-1] = link(prev); out.append(t); pair = False; continue
        if t == "éy":                       # окончание ای после слова
            out[-1] = prev + "í"
        elif t == prev:                     # повтор слова: narm narm, kam kam
            out.append(t)
        elif t in STEM and prev not in PREP:
            out[-1] = prev + STEM[t]
        elif t in SUFFIX or t.endswith("andá") or prev in PREFIX or (prev in FIRST_JOIN and t not in PREP):
            out[-1] = prev + t
        elif prev in NO_EZAFE or t in NO_EZAFE:
            out.append(t)
        elif prev in PREP or t in PREP:
            out.append(t)
        else:
            out[-1] = ezafe(prev); out.append(t)
    return " ".join(out + tail)

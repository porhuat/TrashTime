"""Makes fresh timetables for the app. GitHub runs this once a week, see .github/workflows/timetable.yml.

update.py OLD YUKAII TPE OUT [APP_VERSION]
OLD     folder with the timetables until now: version.json and stops/
YUKAII  the "data" branch of github.com/Yukaii/taiwan-garbage-truck-map
TPE     github.com/stwater20/tpe-trash-countdown
OUT     folder for the new files
"""
import collections, datetime, hashlib, html, json, os, re, sys

CITY = {'T': '臺北市', 'N': '新北市', 'K': '基隆市', 'H': '桃園市', 'O': '新竹市', 'J': '新竹縣', 'L': '苗栗縣', 'B': '臺中市',
        'C': '彰化縣', 'M': '南投縣', 'P': '雲林縣', 'I': '嘉義市', 'Q': '嘉義縣', 'D': '臺南市', 'E': '高雄市', 'V': '屏東縣',
        'Y': '宜蘭縣', 'U': '花蓮縣', 'W': '臺東縣', 'X': '澎湖縣', 'G': '金門縣', 'Z': '連江縣'}
# Cities whose times come from the national site. The second project has all pages of it.
NATIONAL = {'E': 'kaohsiung', 'J': 'hsinchu-county', 'L': 'miaoli', 'P': 'yunlin', 'Q': 'chiayi-county',
            'U': 'hualien', 'W': 'taitung', 'X': 'penghu', 'G': 'kinmen', 'Z': 'lienchiang'}
DAYS = ['sunday', 'monday', 'tuesday', 'wednesday', 'thursday', 'friday', 'saturday']


def clean(text): return re.sub(r'\s+', ' ', html.unescape(str(text or ''))).strip()
def digits(text): return sum(1 << (int(d) % 7) for d in set(text or ''))
def flags(text): return sum(1 << i for i, c in enumerate(text) if c == '1')


def minutes(text):
    t = re.sub(r'\D', '', str(text or ''))
    if len(t) not in (3, 4): return None
    t = int(t[:-2]) * 60 + int(t[-2:])
    return t % 1440


def norm(name):
    """The same place is written in many ways. This makes them equal."""
    s = name.translate(str.maketrans('０１２３４５６７８９（）－', '0123456789()-')).replace('臺', '台')
    s = re.sub(r'[（(〈].*?[)）〉]|\s', '', s)
    s = re.sub(r'號(前|旁|對面|口)$', '號', s)
    s = re.sub(r'路口$', '口', s)
    s = re.sub(r'[與、.及和]', '', s).replace('之', '-')
    for a, b in zip('一二三四五六七八九', '123456789'): s = s.replace(a + '段', b + '段')
    return s


def read(path):
    with open(path, encoding='utf-8') as f: return json.load(f)


def place(lat, lon):
    try: lat, lon = float(str(lat).strip(' .,')), float(str(lon).strip(' .,'))
    except ValueError: return 0.0, 0.0
    return (lat, lon) if 21.8 < lat < 26.5 and 118 < lon < 122.2 else (0.0, 0.0)


PLATE = re.compile(r'(?<![A-Z0-9-])(?:[A-Z]{2,3}-\d{3,4}|\d{3,4}-[A-Z]{2,3})(?![A-Z0-9-])')


# Number plates in the text. More than two trucks for one stop say nothing useful.
def plates(*texts):
    found = list(dict.fromkeys(p for t in texts for p in PLATE.findall(t or '')))
    return ' / '.join(found) if len(found) < 3 else ''


# Each reader gives rows: [district, line, name, village, lat, lon, start, end, garbage, recycling, food, note, plate].
# The plate can be left out. Then it is taken from the name of the line, if it is there.
def taipei(yk):
    for s in read(yk + '/trash-collection-points.json')['result']['results']:
        name = re.sub('^[臺台]北市(' + s['行政區'] + ')?', '', clean(s['地點']))
        # Monday, Tuesday, Thursday, Friday and Saturday. Other days are only in the name of the stop.
        only = set(''.join(re.findall('(?:星期|[週周])([日一二三四五六][、,，日一二三四五六]*)', name))) & set('日一二三四五六')
        days = sum(1 << '日一二三四五六'.index(c) for c in only) if only else 118
        if '無收' in name or '不收' in name: days = 118 & ~days   # these are the days without a truck
        food = 0 if '廚餘車不停' in name else days
        # 24:11 belongs to the round of the evening before, so it stays 24:11.
        late = lambda t: int(t[:-2]) * 60 + int(t[-2:])
        yield [s['行政區'], clean(s['路線'] + ' ' + s['車次']), name, clean(s['里別']), *place(s['緯度'], s['經度']),
               late(s['抵達時間']), late(s['離開時間']), days, days, food, '', plates(s.get('車號'))]


def new_taipei(yk):
    for s in read(yk + '/new-taipei-trash-collection-points.json'):
        t = minutes(s['time'])
        mask = lambda kind: sum(1 << i for i, d in enumerate(DAYS) if s.get(kind + d) == 'Y')
        yield [s['city'], clean(s['linename']), clean(s['name']), clean(s['village']), *place(s['latitude'], s['longitude']),
               t, t, mask('garbage'), mask('recycling'), mask('foodscraps'), clean(s.get('memo'))]


def by_days(yk, name):
    for s in read(yk + '/' + name + '-trash-collection-points.json'):
        a = minutes(s['arrivalTime'])
        yield [clean(s['district']), clean(s['route']), clean(s['location']), clean(s.get('village')),
               *place(s['latitude'], s['longitude']), a, minutes(s.get('departureTime')) or a, digits(s.get('garbageDays')),
               digits(s.get('recyclingDays')), digits(s.get('foodscrapsDays')), '', plates(s.get('car'))]


def yilan(yk):
    # Each day of a line has its own rows. Without the day in the name of the line, they become one stop.
    for x in by_days(yk, 'yilan'):
        x[1] = re.sub(r'\s*[（(][週周][^）)]*[）)]\s*$', '', x[1])
        x[1] = re.sub('^' + x[0] + r'\s*(?=.)', '', x[1])
        x[1] = re.sub(r'^新-(?:[A-Z]+-\d+)?|\s*[A-Z]{3}-\d{4}', '', x[1])
        if not x[6]: continue   # a stop without a time
        x[7] = x[6]
        x[9] = 0   # the city does not say it
        yield x


def chiayi(yk):
    for x in by_days(yk, 'chiayi-city'):
        x[7] = x[6]
        yield x


def taichung(yk):
    found = {}
    for s in read(yk + '/taichung-trash-collection-points.json'):
        key = (s['area'], s['route'], s['location'], s['arrivalTime'])
        row = found.setdefault(key, [s, 0, 0])
        row[1 if s['collectionType'] == 'garbage' else 2] |= 1 << (s['dayOfWeek'] % 7)
    for (district, line, name, a), (s, garbage, recycling) in found.items():
        yield [district, clean(line), clean(re.sub('^[臺台]中市' + district, '', name)), clean(s['village']),
               *place(s['latitude'], s['longitude']), minutes(a), minutes(s['departureTime']), garbage, recycling, 0, '']


def national(tpe, code):
    county = CITY[code]
    for s in read(tpe + '/data/tw/' + NATIONAL[code] + '.json')['stops']:
        name, district, start = clean(s[0]), clean(s[1]), minutes(s[2])
        exact = re.search(r'(2\d\.\d{4,})\s*[,，]?\s*(1[12]\d\.\d{4,})', name)
        nice = clean(re.sub(r'(2\d\.\d{4,})\s*[,，]?\s*(1[12]\d\.\d{4,})', '', name)).strip(' ,，') or name
        nice = re.sub(r'^\d{0,6}\s*(台灣|臺灣)', '', nice)
        nice = re.sub('^[台臺]?' + county.replace('臺', '') + '(?=' + district + ')', '', nice)
        if len(nice) > len(district) + 2: nice = re.sub('^' + district + '(?=.)', '', nice)
        yield [district, clean(s[8]) or district, nice, '', *(place(*exact.groups()) if exact else (0.0, 0.0)),
               start, start, flags(s[5]), flags(s[6]), flags(s[7]), '']


# The national data has no plates for Kaohsiung. The city names its lines after them.
def kaohsiung(yk, tpe):
    rows, cars, lines = list(national(tpe, 'E')), {}, collections.defaultdict(collections.Counter)
    for s in read(yk + '/kaohsiung-trash-collection-points.json'):
        cars[(s['area'], norm(clean(s['location'])), minutes(s['arrivalTime']))] = plates(s['route'])
    for x in rows:
        x.append(cars.get((x[0], norm(x[2]), x[6]), ''))
        if x[12]: lines[(x[0], x[1])][x[12]] += 1
    # One truck drives a line. Its other stops get the plate when all known ones agree.
    for x in rows:
        known = lines[(x[0], x[1])]
        if not x[12] and len(known) == 1: x[12] = next(iter(known))
    return rows


def load(path):
    with open(path, encoding='utf-8') as f:
        for line in f:
            x = line.rstrip('\n').split('\t')
            yield [*x[1:5], float(x[5]), float(x[6]), *map(int, x[7:12]), x[12], x[13] if len(x) > 13 else '']


def middle(values): return sorted(values)[len(values) // 2]


def build(rows, old, rough):
    """Fills what the new file leaves out from the old one: positions, and the days for food and recycling."""
    places, days, any_days = {}, {}, {}
    share = collections.defaultdict(lambda: [0, 0])
    for x in old:
        key = (x[0], norm(x[2]))
        if x[4]: places.setdefault(key, (x[4], x[5], x[11]))
        days.setdefault((x[0], norm(x[2]), x[8]), (x[9], x[10]))
        had = any_days.get(key, (0, 0))
        any_days[key] = (had[0] | x[9], had[1] | x[10])
        share[x[0]][x[10] == x[8]] += 1
    food_missing = not any(x[10] for x in rows)
    seen, cars, out = {}, {}, []
    for x in rows:
        if not x[0] or not x[2] or x[6] is None or not (x[8] | x[9] | x[10]): continue
        if x[7] is None or x[7] < x[6]: x[7] = x[6]
        if len(x) < 13: x.append('')
        x[12] = x[12] or plates(x[1])
        known = places.get((x[0], norm(x[2])))
        if known and (not x[4] or known[2] == '~'): x[4], x[5], x[11] = known[0], known[1], x[11] or known[2]
        if food_missing:
            before = days.get((x[0], norm(x[2]), x[8])) or tuple(d & x[8] for d in any_days.get((x[0], norm(x[2])), (0, 0)))
            no, yes = share[x[0]]
            if any(before): x[10] = before[1]; x[9] = x[9] or before[0]
            elif yes > no * 19: x[10] = x[8]
        key = (x[0], x[1], x[2], x[6])
        if key in seen:
            for i in (8, 9, 10): seen[key][i] |= x[i]
            cars[key].append(x[12])
            continue
        seen[key], cars[key] = x, [x[12]]
        out.append(x)
    for key, x in seen.items(): x[12] = plates(*cars[key])
    # An address lookup that knows only the road gives many stops the same place.
    if rough:
        same = collections.defaultdict(set)
        for x in out:
            if x[4]: same[(round(x[4], 5), round(x[5], 5))].add(norm(x[2]))
        for x in out:
            if x[4] and len(same[(round(x[4], 5), round(x[5], 5))]) >= 4: x[11] = '~'
    # A position far from all others of its district is a mistake.
    district = collections.defaultdict(list)
    for x in out:
        if x[4]: district[x[0]].append(x)
    for group in district.values():
        lat, lon = middle([x[4] for x in group]), middle([x[5] for x in group])
        far = lambda x: (((x[4] - lat) * 110.6) ** 2 + ((x[5] - lon) * 101) ** 2) ** .5
        limit = max(8, sorted(map(far, group))[int(len(group) * .95)] * 2)
        for x in [x for x in group if far(x) > limit]: x[4] = x[5] = 0.0
    return out


def write(code, rows):
    return ''.join('\t'.join(map(str, [code, *x[:4], round(x[4], 5), round(x[5], 5), *x[6:]])) + '\n' for x in rows)


def main(old, yk, tpe, out, app=''):
    readers = {'T': lambda: taipei(yk), 'N': lambda: new_taipei(yk), 'K': lambda: by_days(yk, 'keelung'),
               'H': lambda: by_days(yk, 'taoyuan'), 'O': lambda: by_days(yk, 'hsinchu'), 'D': lambda: by_days(yk, 'tainan'),
               'Y': lambda: yilan(yk), 'I': lambda: chiayi(yk), 'B': lambda: taichung(yk)}
    for code in NATIONAL: readers[code] = lambda code=code: national(tpe, code)
    readers['E'] = lambda: kaohsiung(yk, tpe)
    today = (datetime.datetime.now(datetime.timezone.utc) + datetime.timedelta(hours=8)).strftime('%Y-%m-%d')
    before = read(old + '/version.json')['stops'] if os.path.exists(old + '/version.json') else {}
    os.makedirs(out + '/stops', exist_ok=True)
    version = {}
    for code in CITY:
        with open(f'{old}/stops/{code}.tsv', encoding='utf-8') as f: text = f.read()
        had = list(load(f'{old}/stops/{code}.tsv'))
        if had and text.split('\n', 1)[0].count('\t') < 13:   # a file from before the plates
            for x in had: x[12] = plates(x[1])
            text = write(code, had)
        date, news = before.get(code, {}).get('date', '2026-12-24'), 'stays as it is'
        if code in readers:
            try:
                rows = build(list(readers[code]()), had, code not in 'TNKHOY')
                placed = lambda l: sum(1 for x in l if x[4])
                # Less than before by a lot means that something went wrong, not that the trucks stopped.
                if len(rows) < len(had) * .85 or placed(rows) < placed(had) * .85:
                    news = f'NOT TAKEN: {len(rows)} stops, {placed(rows)} with a position'
                elif sorted(write(code, rows).splitlines()) == sorted(text.splitlines()): news = 'no change'
                else:
                    ids = lambda l: {(x[0], x[1], x[2], x[6]) for x in l}
                    news = f'new: {len(ids(rows) - ids(had))} stops came, {len(ids(had) - ids(rows))} went'
                    text, date, had = write(code, rows), today, rows
            except Exception as e:   # one broken file must not stop the other cities
                news = f'NOT TAKEN: {type(e).__name__} {e}'
        with open(f'{out}/stops/{code}.tsv', 'w', encoding='utf-8', newline='\n') as f: f.write(text)
        version[code] = {'date': date, 'rows': len(had), 'sha256': hashlib.sha256(text.encode()).hexdigest()}
        print(code, CITY[code], len(had), news)
    with open(out + '/version.json', 'w', encoding='utf-8', newline='\n') as f:
        json.dump({'checked': today, 'app': app.lstrip('v'), 'stops': version}, f, indent=1)


if __name__ == '__main__': main(*sys.argv[1:])

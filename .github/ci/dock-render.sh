#!/usr/bin/env bash
# Test-only: draws the navigation dock in every style and option on a real emulator and keeps the screenshots, so the
# dock is looked at, not only measured. Usage: dock-render.sh OUT_DIR APK [all|quick]
# Writes OUT_DIR/dock/*.png (bottom of the screen), OUT_DIR/full/*.png (whole screen), OUT_DIR/settings/*.png,
# OUT_DIR/views/*.png (history views, feed), OUT_DIR/sources/*.png (sources screen), OUT_DIR/stats/*.png
# (statistics), OUT_DIR/logcat-*.txt and OUT_DIR/run.log.
set -u
OUT=${1:?out dir}
APK=${2:?apk}
SCOPE=${3:-all}
mkdir -p "$OUT/dock" "$OUT/full" "$OUT/settings" "$OUT/views"
PKG=io.github.landwarderer.futon.debug
ACTIVITY=$PKG/io.github.landwarderer.futon.main.ui.MainActivity
SETTINGS=$PKG/io.github.landwarderer.futon.settings.SettingsActivity
PREFS=/data/data/$PKG/shared_prefs/${PKG}_preferences.xml
DB=/data/data/$PKG/databases/futon-db
COVERS=/data/data/$PKG/files/render-covers
TMP=$(mktemp -d)
log() { echo "[$(date +%T)] $*" | tee -a "$OUT/run.log"; }

dump_ui() {
	adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
	adb pull /sdcard/ui.xml "$TMP/ui.xml" > /dev/null 2>&1
}

# Centre of the first node whose content-desc or text is $1, from the last dump.
node_xy() {
	python3 - "$TMP/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
try:
	root = ET.parse(sys.argv[1]).getroot()
except Exception:
	sys.exit(0)
target = sys.argv[2]
for n in root.iter('node'):
	desc, text = n.get('content-desc') or '', n.get('text') or ''
	# Exact, or the start of it: a tab with a badge reads "Feed, 16 new", a new setting ends in an invisible mark.
	if target in (desc, text) or desc.startswith(target) or text.startswith(target):
		x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
		print((x1 + x2) // 2, (y1 + y2) // 2)
		break
PY
}

dismiss_dialogs() {
	dump_ui
	local xy
	for label in "No thanks" "Wait" "Close app" "OK" "Got it"; do
		xy=$(node_xy "$label")
		if [ -n "$xy" ]; then
			log "dismissing '$label'"
			adb shell input tap $xy
			sleep 1
			dump_ui
		fi
	done
}

tap() {
	dump_ui
	local xy
	xy=$(node_xy "$1")
	if [ -z "$xy" ]; then
		log "no node '$1'"
		return 1
	fi
	adb shell input tap $xy
}

# Opens Clio's settings. A stray swipe can open a system page from them (Appearance > Language starts Android's app
# language picker in Clio's task); it would then come back on every later start and hide the settings, so the system
# settings app is stopped first.
open_settings() {
	adb shell am force-stop com.android.settings
	adb shell am start -W -n "$SETTINGS" > /dev/null
}

scroll_to_and_tap() {
	local scrolled=0
	for _ in $(seq 1 14); do
		dump_ui
		local xy
		xy=$(node_xy "$1")
		if [ -n "$xy" ] && [ "$scrolled" = 1 ]; then
			# A list still flinging takes the first tap to stop; let it settle and read the position again.
			sleep 2
			dump_ui
			xy=$(node_xy "$1")
			scrolled=0
		fi
		if [ -n "$xy" ]; then
			adb shell input tap $xy
			return 0
		fi
		adb shell input swipe 540 1800 540 1000 300
		scrolled=1
		sleep 1
	done
	log "could not find '$1'"
	cp "$TMP/ui.xml" "$OUT/settings/not-found-${1// /_}.xml" 2>/dev/null
	full_shot "$OUT/settings/not-found-${1// /_}.png"
	return 1
}

full_shot() { adb exec-out screencap -p > "$1"; }

# Bottom 760 px of the screen: the dock with its Continue button and the content right above it.
dock_shot() {
	full_shot "$TMP/s.png"
	python3 -c "
from PIL import Image
im = Image.open('$TMP/s.png')
w, h = im.size
im.crop((0, h - 760, w, h)).save('$OUT/dock/$1.png', optimize=True)
"
	log "dock $1"
}

# set_prefs key=bool:true key=int:52 key=string:SELECTED key=remove: ... (stops the app first)
set_prefs() {
	adb shell am force-stop $PKG
	adb pull "$PREFS" "$TMP/prefs.xml" > /dev/null 2>&1 ||
		echo '<?xml version="1.0" encoding="utf-8" standalone="yes" ?><map></map>' > "$TMP/prefs.xml"
	python3 - "$TMP/prefs.xml" "$@" <<'PY'
import sys, xml.etree.ElementTree as ET
path = sys.argv[1]
tree = ET.parse(path)
root = tree.getroot()
for arg in sys.argv[2:]:
	key, spec = arg.split('=', 1)
	kind, value = spec.split(':', 1)
	for el in list(root):
		if el.get('name') == key:
			root.remove(el)
	if kind == 'remove':
		continue
	if kind == 'string':
		ET.SubElement(root, 'string', name=key).text = value
	else:
		ET.SubElement(root, kind, name=key, value=value)
tree.write(path, encoding='utf-8', xml_declaration=True)
PY
	adb push "$TMP/prefs.xml" "$PREFS" > /dev/null
	fix_owner "$PREFS"
}

fix_owner() {
	local owner
	owner=$(adb shell stat -c %u:%g /data/data/$PKG | tr -d '\r')
	adb shell chown "$owner" "$1"
	adb shell restorecon "$1" > /dev/null 2>&1 || true
}

launch() {
	adb shell am force-stop $PKG
	adb shell am start -W -n "$ACTIVITY" > /dev/null
	sleep "${1:-5}"
}

seed() {
	adb shell am force-stop $PKG
	python3 - "$TMP/covers" <<'PY'
import os, sys, colorsys
from PIL import Image, ImageDraw, ImageFont
out = sys.argv[1]
os.makedirs(out, exist_ok=True)
for i in range(16):
	r, g, b = (int(c * 255) for c in colorsys.hsv_to_rgb(i / 16, 0.55, 0.85))
	im = Image.new('RGB', (260, 360), (r, g, b))
	d = ImageDraw.Draw(im)
	for k in range(0, 360, 24):
		d.line((0, k, 260, k + 120), fill=(r // 2, g // 2, b // 2), width=6)
	d.rectangle((20, 250, 240, 330), fill=(255, 255, 255))
	d.text((40, 275), f"COVER {i + 1:02d}", fill=(0, 0, 0), font=ImageFont.load_default(size=28))
	im.save(f'{out}/{i + 1:02d}.png')
PY
	adb shell mkdir -p $COVERS
	adb push "$TMP/covers/." $COVERS/ > /dev/null
	local owner
	owner=$(adb shell stat -c %u:%g /data/data/$PKG | tr -d '\r')
	adb shell chown -R "$owner" /data/data/$PKG/files
	adb shell restorecon -R /data/data/$PKG/files > /dev/null 2>&1 || true
	adb pull "$DB" "$TMP/db" > /dev/null 2>&1
	adb pull "$DB-wal" "$TMP/db-wal" > /dev/null 2>&1
	python3 - "$TMP/db" "$COVERS" <<'PY' 2>&1 | tee -a "$OUT/run.log"
import sqlite3, sys, time
db = sqlite3.connect(sys.argv[1])
covers = sys.argv[2]
def insert(table, values):
	cols = db.execute(f'PRAGMA table_info({table})').fetchall()
	if not cols:
		print('no table', table)
		return
	names, params = [], []
	for _, name, ctype, notnull, default, pk in cols:
		if name in values:
			names.append(name); params.append(values[name])
		elif notnull and default is None and not pk:
			names.append(name); params.append(0 if ctype.upper() in ('INTEGER', 'REAL') else '')
	quoted = ",".join(f'"{n}"' for n in names)
	db.execute(f'INSERT OR REPLACE INTO "{table}" ({quoted}) VALUES ({",".join("?" * len(names))})', params)
now = int(time.time() * 1000)
titles = ['Northern Lights', 'The Quiet Harbor', 'Ember Road', 'Paper Moons', 'Glass Garden', 'Tidewalker',
	'Silver Orchard', 'Lantern Street', 'Hollow Peak', 'Saltwind', 'Echo Valley', 'Starling Hours',
	'Midnight Atlas', 'Copper Sky', 'Willow Gate', 'Blue Hour']
# Four covers come over the network (through the app's HTTP client), the rest from files.
web = {2: 'https://raw.githubusercontent.com/madebycli/Clio/devel/futon.png',
	5: 'https://raw.githubusercontent.com/madebycli/Clio/devel/futonmono.png',
	8: 'https://raw.githubusercontent.com/madebycli/Clio/devel/metadata/en-US/images/phoneScreenshots/1.png',
	11: 'https://raw.githubusercontent.com/madebycli/Clio/devel/metadata/en-US/images/phoneScreenshots/2.png'}
for i, title in enumerate(titles):
	mid = 700001 + i
	insert('manga', {
		'manga_id': mid, 'title': title, 'url': f'/sample/{i}', 'public_url': f'https://example.org/{i}',
		'rating': -1.0, 'nsfw': 0, 'cover_url': web.get(i, f'file://{covers}/{i + 1:02d}.png'), 'source': 'MANGADEX',
	})
	insert('history', {
		'manga_id': mid, 'created_at': now - i * 3600000 * 20, 'updated_at': now - i * 3600000 * 20,
		'chapter_id': 1, 'page': 0, 'scroll': 0.0, 'percent': (i * 37 % 100) / 100, 'deleted_at': 0,
		'chapters': 40,
	})
	insert('favourite_categories', {
		'category_id': 1, 'created_at': now, 'sort_key': 1, 'title': 'Reading', 'order': 'NEWEST',
		'track': 1, 'show_in_lib': 1, 'deleted_at': 0,
	})
	insert('favourites', {
		'manga_id': mid, 'category_id': 1, 'sort_key': i, 'pinned': 0, 'created_at': now - i * 1000, 'deleted_at': 0,
	})
	insert('tracks', {
		'manga_id': mid, 'last_chapter_id': 1, 'chapters_new': (i * 7) % 12 + 1, 'last_check_time': now,
		'last_chapter_date': now - i * 3600000, 'last_result': 1,
	})
	insert('track_logs', {
		'id': 900001 + i, 'manga_id': mid, 'chapters': f'Chapter {40 + i}', 'created_at': now - i * 3600000,
		'unread': 1,
	})
# The first manga has chapters, so its details show a chapter list without the network.
for c in range(40):
	insert('chapters', {
		'chapter_id': 800001 + c, 'manga_id': 700001, 'name': f'Chapter {c + 1}', 'number': float(c + 1),
		'volume': 0, 'url': f'/sample/0/{c + 1}', 'scanlator': 'Official', 'upload_date': now - (40 - c) * 86400000,
		'branch': None, 'source': 'MANGADEX', 'index': c,
	})
# And enough details to scroll above the collapsed sheet, for the compact dock.
db.execute("UPDATE manga SET alt_title = ?, author = ?, state = ? WHERE manga_id = 700001",
	('Aurora Borealis / Polarlicht / Les Aurores', 'A. Writer, B. Artist', 'ONGOING'))
genres = ['Action', 'Adventure', 'Comedy', 'Drama', 'Fantasy', 'Historical', 'Horror', 'Mystery', 'Romance',
	'Sci-Fi', 'Slice of Life', 'Sports', 'Supernatural', 'Thriller', 'Tragedy', 'Magic', 'Music', 'School Life',
	'Martial Arts', 'Mecha', 'Military', 'Psychological', 'Space', 'Survival', 'Time Travel', 'Travel',
	'Post-Apocalyptic', 'Cooking', 'Detective', 'Monsters', 'Mythology', 'Office Workers', 'Philosophical',
	'Pirates', 'Samurai', 'Steampunk', 'Superhero', 'Villainess', 'Wuxia', 'Zombies']
for t, genre in enumerate(genres):
	insert('tags', {'tag_id': 600001 + t, 'title': genre, 'key': genre.lower(), 'source': 'MANGADEX', 'pinned': 0})
	insert('manga_tags', {'manga_id': 700001, 'tag_id': 600001 + t})
# Three novels (in the history, hidden in the manga mode) and some genres for the other titles, for the statistics.
for n, title in enumerate(['River of Stars', 'The Last Archivist', 'Moth and Lantern']):
	mid = 700017 + n
	insert('manga', {
		'manga_id': mid, 'title': title, 'url': f'/novel/{n}', 'public_url': f'https://example.org/novel/{n}',
		'rating': -1.0, 'nsfw': 0, 'cover_url': f'file://{covers}/{13 + n:02d}.png', 'source': 'ROYALROAD',
	})
	insert('history', {
		'manga_id': mid, 'created_at': now - n * 3600000 * 30, 'updated_at': now - n * 3600000 * 30,
		'chapter_id': 1, 'page': 0, 'scroll': 0.0, 'percent': 0.3 + n * 0.2, 'deleted_at': 0, 'chapters': 120,
	})
for i in range(1, 10):
	for t in ((i * 3) % 12, (i * 5 + 2) % 12, (i * 7 + 4) % 12):
		insert('manga_tags', {'manga_id': 700001 + i, 'tag_id': 600001 + t})
# Reading sessions over the last 75 days, as the reader records them (start, duration in ms, pages), none
# overlapping. Every day of the last three has reading, so a streak shows.
import random
rnd = random.Random(11)
day0 = time.mktime(time.localtime()[:3] + (0, 0, 0, 0, 0, -1)) * 1000
readers = [700001 + i for i in range(10)] + [700017, 700018, 700019]
weights = [9, 6, 5, 4, 3, 3, 2, 2, 1, 1, 4, 3, 2]
for d in range(75):
	if d > 2 and rnd.random() > 0.55:
		continue
	start = day0 - d * 86400000 + rnd.choice([7, 12, 18, 20, 21, 22]) * 3600000 + rnd.randint(0, 40) * 60000
	for _ in range(rnd.randint(1, 3)):
		mid = rnd.choices(readers, weights)[0]
		minutes = rnd.randint(6, 48)
		start_ms = int(start)
		if start_ms + minutes * 60000 > now:
			break
		pages = rnd.randint(1, 3) if mid >= 700017 else minutes * rnd.randint(2, 4)
		insert('stats', {'manga_id': mid, 'started_at': start_ms, 'duration': minutes * 60000, 'pages': pages})
		start += (minutes + rnd.randint(5, 90)) * 60000
db.commit()
db.execute('PRAGMA wal_checkpoint(TRUNCATE)')
db.close()
print('seeded')
PY
	adb shell rm -f "$DB-wal" "$DB-shm"
	adb push "$TMP/db" "$DB" > /dev/null
	fix_owner "$DB"
}

# ------------------------------------------------------------------------------------------------------------------

log "device: $(adb shell getprop ro.product.model) API $(adb shell getprop ro.build.version.sdk)"
adb root > /dev/null; sleep 3; adb wait-for-device
adb shell settings put global hide_error_dialogs 1
adb install -r -g "$APK" | tee -a "$OUT/run.log"
adb shell cmd uimode night yes > /dev/null 2>&1
launch 10
set_prefs onboarding_version=int:1 mode_switcher_spotlight_shown=boolean:true sources_version=int:1 \
	main_fab=boolean:true nav_pinned=boolean:false
launch 8
dismiss_dialogs
seed
# Clio 10.6 knows only its former floating bar; 11.x reads dock_style. Both sets are written, each reads its own.
VERSION=$(adb shell dumpsys package $PKG | grep -m1 versionName | tr -d '\r' | sed 's/.*=//')
log "app version $VERSION"
adb logcat -c

# Whether the app (Clio 10.6) only knows the former floating bar.
IS_LEGACY=0
case "$VERSION" in 10.*) IS_LEGACY=1 ;; esac

# One configuration: History tab (Continue shown) and Favorites tab (Continue only with the cover).
render() {
	local name=$1; shift
	set_prefs "$@"
	launch 5
	dock_shot "${name}__history"
	if tap Favorites; then
		sleep 2
		dock_shot "${name}__favorites"
	fi
}

if [ "$IS_LEGACY" = 1 ]; then
	for label in NONE ALL SELECTED SELECTED_BESIDE; do
		for cover in false true; do
			render "v106_floating_${label}_cover-${cover}" nav_floating=boolean:true nav_label_mode=string:$label \
				main_fab_round=boolean:$cover
		done
	done
	render "v106_docked_SELECTED_cover-true" nav_floating=boolean:false nav_label_mode=string:SELECTED \
		main_fab_round=boolean:true
	set_prefs nav_floating=boolean:true nav_label_mode=string:SELECTED_BESIDE main_fab_round=boolean:true
	launch 5
	full_shot "$OUT/full/v106_floating_beside_cover.png"
	adb shell settings put global debug.force_rtl 1
	render "v106_floating_SELECTED_BESIDE_cover-true_rtl" nav_floating=boolean:true \
		nav_label_mode=string:SELECTED_BESIDE main_fab_round=boolean:true
	adb shell settings put global debug.force_rtl 0
else
	# Clio 11.1: five styles; Clio's options (label beside the icon, cover, side, full width, size) belong to Floating.
	for label in NONE ALL SELECTED SELECTED_BESIDE; do
		for full in false true; do
			for cover in false true; do
				render "FLOATING_${label}_full-${full}_cover-${cover}" dock_style=string:FLOATING \
					nav_label_mode=string:$label dock_full_width=boolean:$full main_fab_round=boolean:$cover \
					dock_beside_right=remove: minimal_theme=boolean:false continue_screens=string:HISTORY
			done
		done
	done
	LABELS="NONE ALL SELECTED"
	[ "$SCOPE" = quick ] && LABELS="SELECTED"
	for style in TUFTED MERGED CLASSIC; do
		for label in $LABELS; do
			for compact in false true; do
				[ "$style" = CLASSIC ] && [ "$compact" = true ] && continue
				render "${style}_${label}_compact-${compact}" dock_style=string:$style nav_label_mode=string:$label \
					minimal_theme=boolean:$compact main_fab_round=boolean:false
			done
		done
	done
	# Clio's options set while on Floating must not reach Futon's styles.
	for style in TUFTED MERGED CLASSIC; do
		render "${style}_clio-options-set" dock_style=string:$style nav_label_mode=string:SELECTED_BESIDE \
			minimal_theme=boolean:false main_fab_round=boolean:true dock_beside_right=boolean:false \
			nav_accent=boolean:true dock_full_width=boolean:true
	done
	set_prefs nav_accent=remove: dock_full_width=remove:
	# Compact (Futon 10.0's Beside look): Continue on History only, where the bar takes its room on the other tabs, or
	# on every main screen. Clio's options and the labels set for the other styles must not reach it.
	for screens in HISTORY ALL; do
		render "COMPACT_continue-${screens}" dock_style=string:COMPACT continue_screens=string:$screens \
			nav_label_mode=string:NONE main_fab_round=boolean:false minimal_theme=boolean:false
	done
	render "COMPACT_clio-options-set" dock_style=string:COMPACT continue_screens=string:HISTORY \
		nav_label_mode=string:ALL main_fab_round=boolean:true nav_accent=boolean:true dock_full_width=boolean:false \
		minimal_theme=boolean:true dock_beside_right=boolean:true
	set_prefs nav_accent=remove: dock_full_width=remove: dock_beside_right=remove: minimal_theme=boolean:false
	# The Compact style's own Continue settings: the right side, the cover and the read icon.
	render "COMPACT_continue-right" dock_style=string:COMPACT continue_screens=string:HISTORY \
		nav_label_mode=string:NONE main_fab_round=boolean:false dock_compact_continue_right=boolean:true
	render "COMPACT_continue-right_cover_read-icon" dock_style=string:COMPACT \
		dock_compact_continue_right=boolean:true dock_compact_continue_cover=boolean:true \
		dock_compact_read_icon=boolean:true
	render "COMPACT_continue-left_read-icon" dock_style=string:COMPACT dock_compact_continue_right=boolean:false \
		dock_compact_continue_cover=boolean:false dock_compact_read_icon=boolean:true
	set_prefs dock_compact_continue_right=remove: dock_compact_continue_cover=remove: dock_compact_read_icon=remove:
	render "FLOATING_SELECTED_continue-ALL" dock_style=string:FLOATING continue_screens=string:ALL \
		nav_label_mode=string:SELECTED main_fab_round=boolean:false
	set_prefs continue_screens=string:HISTORY
	render "FLOATING_SELECTED_BESIDE_left_full" dock_style=string:FLOATING nav_label_mode=string:SELECTED_BESIDE \
		dock_beside_right=boolean:false dock_full_width=boolean:true main_fab_round=boolean:true
	# Size, shape and gaps as chosen in the settings (stored per style).
	render "FLOATING_SELECTED_BESIDE_h72_r12_gap24_side4_op70" dock_style=string:FLOATING \
		nav_label_mode=string:SELECTED_BESIDE main_fab_round=boolean:true dock_beside_right=remove: \
		dock_full_width=remove: nav_height_floating=int:72 nav_corner_radius_floating=int:12 \
		nav_spacing_floating=int:24 nav_side_spacing_floating=int:4 nav_opacity_floating=int:70
	set_prefs nav_height_floating=remove: nav_corner_radius_floating=remove: nav_spacing_floating=remove: \
		nav_side_spacing_floating=remove: nav_opacity_floating=remove:
	render "FLOATING_SELECTED_capsule-off" dock_style=string:FLOATING nav_label_mode=string:SELECTED \
		nav_capsule=boolean:false main_fab_round=boolean:false
	render "FLOATING_SELECTED_BESIDE_capsule-off" dock_style=string:FLOATING nav_label_mode=string:SELECTED_BESIDE \
		nav_capsule=boolean:false main_fab_round=boolean:false
	render "FLOATING_SELECTED_accent" dock_style=string:FLOATING nav_label_mode=string:SELECTED \
		nav_capsule=boolean:true nav_accent=boolean:true main_fab_round=boolean:false
	set_prefs nav_accent=remove: nav_capsule=remove:
	# Right to left.
	adb shell settings put global debug.force_rtl 1
	render "FLOATING_SELECTED_BESIDE_cover-true_rtl" dock_style=string:FLOATING \
		nav_label_mode=string:SELECTED_BESIDE minimal_theme=boolean:false main_fab_round=boolean:true
	render "FLOATING_SELECTED_full_cover-true_rtl" dock_style=string:FLOATING nav_label_mode=string:SELECTED \
		dock_full_width=boolean:true main_fab_round=boolean:true
	render "COMPACT_rtl" dock_style=string:COMPACT nav_label_mode=string:NONE main_fab_round=boolean:false
	for style in TUFTED MERGED; do
		render "${style}_SELECTED_rtl" dock_style=string:$style nav_label_mode=string:SELECTED \
			minimal_theme=boolean:false main_fab_round=boolean:false
	done
	set_prefs dock_full_width=remove:
	adb shell settings put global debug.force_rtl 0
	# Light theme.
	adb shell cmd uimode night no > /dev/null 2>&1
	render "FLOATING_SELECTED_BESIDE_cover-true_light" dock_style=string:FLOATING \
		nav_label_mode=string:SELECTED_BESIDE main_fab_round=boolean:true
	render "TUFTED_SELECTED_light" dock_style=string:TUFTED nav_label_mode=string:SELECTED \
		main_fab_round=boolean:false
	render "COMPACT_light" dock_style=string:COMPACT nav_label_mode=string:NONE main_fab_round=boolean:false
	adb shell cmd uimode night yes > /dev/null 2>&1

	# The label beside the icon while the selection moves: a few frames right after the tap.
	set_prefs dock_style=string:FLOATING nav_label_mode=string:SELECTED_BESIDE main_fab_round=boolean:false
	launch 5
	adb shell settings put global window_animation_scale 1
	adb shell settings put global transition_animation_scale 1
	adb shell settings put global animator_duration_scale 3
	tap Explore
	for n in 1 2 3 4 5 6; do
		dock_shot "anim_FLOATING_SELECTED_BESIDE_to-explore_f$n"
	done
	adb shell settings put global animator_duration_scale 1

	# Continue leaving and coming back as the tab changes (History only): the bar widens into its room and gives it
	# back. Compact and Floating.
	for style in COMPACT FLOATING; do
		set_prefs dock_style=string:$style nav_label_mode=string:NONE main_fab_round=boolean:false \
			continue_screens=string:HISTORY
		launch 5
		adb shell settings put global animator_duration_scale 3
		tap Favorites
		for n in 1 2 3 4 5 6; do
			dock_shot "anim_${style}_continue-leaves_f$n"
		done
		tap History
		for n in 1 2 3 4 5 6; do
			dock_shot "anim_${style}_continue-returns_f$n"
		done
		adb shell settings put global animator_duration_scale 1
	done

	# The dock's view tree with the cover on, to see whether the cover view exists and where it is.
	set_prefs dock_style=string:FLOATING nav_label_mode=string:SELECTED main_fab_round=boolean:true
	launch 6
	adb shell dumpsys activity top > "$OUT/dumpsys-cover.txt" 2>&1


	# Whole screens.
	for style in FLOATING COMPACT TUFTED MERGED; do
		set_prefs dock_style=string:$style nav_label_mode=string:SELECTED_BESIDE main_fab_round=boolean:true \
			minimal_theme=boolean:false
		launch 6
		full_shot "$OUT/full/${style}_history.png"
	done

	# The history views and the feed: are the covers loaded?
	set_prefs dock_style=string:FLOATING nav_label_mode=string:SELECTED main_fab_round=boolean:true
	for mode in RECENT CALENDAR SHELF WHEEL LIST; do
		set_prefs history_view_mode=string:$mode
		launch 8
		full_shot "$OUT/views/history_${mode}.png"
		log "view history $mode"
	done
	launch 6
	if tap Feed; then
		sleep 6
		full_shot "$OUT/views/feed.png"
	fi
	# Favorites: the category tabs under the search bar, with the default gap and compact, docked and floating.
	for floating in false true; do
		for compact in false true; do
			set_prefs dock_style=string:FLOATING top_bar_floating=boolean:$floating \
				favourites_tabs_compact=boolean:$compact
			launch 6
			if tap Favorites; then
				sleep 2
				full_shot "$OUT/views/favourites_floating-${floating}_compact-${compact}.png"
			fi
		done
	done
	set_prefs top_bar_floating=remove: favourites_tabs_compact=remove:
	adb logcat -d > "$OUT/logcat-views.txt" 2>&1
	adb logcat -c

	# The settings page of the bar, per style, scrolled through.
	for style in FLOATING COMPACT TUFTED MERGED CLASSIC; do
		set_prefs dock_style=string:$style nav_label_mode=string:SELECTED main_fab_round=boolean:true
		adb shell am force-stop $PKG
		open_settings
		sleep 3
		if scroll_to_and_tap "Appearance" && sleep 2 && scroll_to_and_tap "Navigation bar"; then
			sleep 3
			for n in 1 2 3 4; do
				full_shot "$OUT/settings/${style}_$n.png"
				adb shell input swipe 540 1900 540 900 400
				sleep 1
			done
		fi
	done

	# The large preview of the settings: a tab tapped there moves Continue as the main screen would.
	set_prefs dock_style=string:COMPACT continue_screens=string:HISTORY main_fab=boolean:true
	adb shell am force-stop $PKG
	open_settings
	sleep 3
	if scroll_to_and_tap "Appearance" && sleep 2 && scroll_to_and_tap "Navigation bar"; then
		sleep 3
		dump_ui
		SIZE=$(adb shell wm size | tail -1 | tr -d '\r' | sed 's/.*: //')
		DPI=$(adb shell wm density | tail -1 | tr -d '\r' | sed 's/.*: //')
		PREVIEW_XY=$(python3 - "$TMP/ui.xml" "Preview of the navigation bar" "$SIZE" "$DPI" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
w, h = map(int, sys.argv[3].split('x'))
d = int(sys.argv[4]) / 160
for n in root.iter('node'):
	if (n.get('content-desc') or '').startswith(sys.argv[2]):
		x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
		# PhonePreviewView: the phone at the screen's width, drawn scaled into the card less 28 dp on each side, its
		# bezel 10 dp. The bar's middle sits above the bezel, the gesture inset (24 dp), the gap (8 dp) and half the bar.
		scale = min(1.0, ((x2 - x1) - 56 * d) / (min(w, h) + 20 * d))
		print(int(x1 + (x2 - x1) * 0.62), int(y2 - (10 + 24 + 8 + 28) * d * scale))
		break
PY
)
		full_shot "$OUT/settings/preview-tap_0_history.png"
		if [ -n "$PREVIEW_XY" ]; then
			log "preview tab at $PREVIEW_XY"
			adb shell input tap $PREVIEW_XY
			sleep 2
			full_shot "$OUT/settings/preview-tap_1_other-tab.png"
			set_prefs continue_screens=string:ALL
			open_settings
			sleep 3
			scroll_to_and_tap "Appearance" && sleep 2 && scroll_to_and_tap "Navigation bar" && sleep 3
			adb shell input tap $PREVIEW_XY
			sleep 2
			full_shot "$OUT/settings/preview-tap_2_other-tab_all-screens.png"
		else
			log "no preview card found"
		fi
	fi
	set_prefs continue_screens=string:HISTORY

	# Two sliders: moving one must leave the other alone (recycled rows).
	set_prefs dock_style=string:FLOATING
	adb shell am force-stop $PKG
	open_settings
	sleep 3
	if scroll_to_and_tap "Appearance" && sleep 2 && scroll_to_and_tap "Navigation bar"; then
		sleep 3
		scroll_to_and_tap "Corner radius of the bar" > /dev/null
		sleep 1
		dump_ui
		cp "$TMP/ui.xml" "$OUT/settings/sliders-before.xml"
		full_shot "$OUT/settings/sliders_1_before.png"
		# The sliders are not in the accessibility tree: each is found right below its title.
		python3 - "$TMP/ui.xml" > "$TMP/sliders.txt" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
titles = ('Minimum height of the bar', 'Corner radius of the bar', 'Distance from the bottom edge')
for n in root.iter('node'):
	if (n.get('text') or '') in titles:
		x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
		print(f'[{x1},{y2 + 20}][1020,{y2 + 110}]')
PY
		log "sliders: $(tr '\n' ' ' < "$TMP/sliders.txt")"
		# Drags every slider on screen once from 20 % to 80 % and back to 30 %, screenshot after each.
		i=0
		while read -r bounds; do
			i=$((i + 1))
			read -r x1 y1 x2 y2 < <(echo "$bounds" | grep -o '[0-9]\+' | tr '\n' ' ')
			y=$(((y1 + y2) / 2))
			adb shell input swipe $((x1 + (x2 - x1) * 2 / 10)) $y $((x1 + (x2 - x1) * 8 / 10)) $y 600
			sleep 1
			full_shot "$OUT/settings/sliders_2_after-drag-$i.png"
			adb shell input swipe $((x1 + (x2 - x1) * 8 / 10)) $y $((x1 + (x2 - x1) * 3 / 10)) $y 600
			sleep 1
			full_shot "$OUT/settings/sliders_3_after-back-$i.png"
		done < "$TMP/sliders.txt"
		adb pull "$PREFS" "$OUT/settings/prefs-after-sliders.xml" > /dev/null 2>&1
	fi
	# Settings > Manga sources > Network: the default user agent, a custom one, and clearing every cookie.
	set_prefs user_agent_preset=string:WEBVIEW
	open_settings
	sleep 3
	if scroll_to_and_tap "Manga sources" && sleep 3 && scroll_to_and_tap "Default user agent"; then
		sleep 2
		full_shot "$OUT/settings/sources-network_1_user-agent-dialog.png"
		if tap "Custom"; then
			sleep 2
			full_shot "$OUT/settings/sources-network_2_custom.png"
		fi
		if scroll_to_and_tap "Clear cookies"; then
			sleep 2
			full_shot "$OUT/settings/sources-network_3_clear-cookies.png"
			adb shell input keyevent KEYCODE_BACK; sleep 1
		fi
		adb pull "$PREFS" "$OUT/settings/prefs-after-sources-network.xml" > /dev/null 2>&1
	fi
	adb shell input keyevent KEYCODE_BACK; sleep 1
	set_prefs user_agent_preset=string:WEBVIEW
	open_settings
	sleep 3
	# The main screen after leaving the settings.
	adb shell input keyevent KEYCODE_BACK; sleep 1
	adb shell input keyevent KEYCODE_BACK; sleep 1
	adb shell am start -W -n "$ACTIVITY" > /dev/null
	sleep 4
	full_shot "$OUT/full/after-settings.png"
fi
# The details of a manga with Kototoro's modern chapter dock: half open, fully open (the read pill shrinks into the
# tools pill) and back, as screenshots and as a screen recording of the motion. Also the details with the dock off.
if [ "$IS_LEGACY" = 0 ]; then
	mkdir -p "$OUT/details"
	DETAILS=$PKG/io.github.landwarderer.futon.details.ui.DetailsActivity
	open_details() {
		adb shell am force-stop $PKG
		adb shell am start -W -n "$DETAILS" --el id 700001 > /dev/null
		sleep 6
		dismiss_dialogs
		# Without the network the source cannot load the manga, and "Content unavailable" covers the details.
		for _ in 1 2; do
			dump_ui
			read -r cx ctop cbottom <<< "$(node_bounds button_close)"
			[ -n "$ctop" ] || break
			adb shell input tap "$cx" $(((ctop + cbottom) / 2))
			sleep 1.5
		done
	}
	# Top and bottom of the node with resource id $1 in the last dump, as "x top bottom".
	node_bounds() {
		python3 - "$TMP/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter('node'):
	if (n.get('resource-id') or '').endswith(':id/' + sys.argv[2]):
		x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
		print((x1 + x2) // 2, y1, y2)
		break
PY
	}
	for mode in modern classic; do
		if [ "$mode" = modern ]; then
			set_prefs details_pill_dock=boolean:true history_view_mode=remove:
		else
			set_prefs details_pill_dock=remove:
		fi
		open_details
		full_shot "$OUT/details/${mode}_1_start.png"
		dump_ui
		cp "$TMP/ui.xml" "$OUT/details/${mode}_ui-start.xml"
		# The top of the sheet. Not its handle: open, the modern sheet has none, and the dump leaves it out.
		read -r hx htop hbottom <<< "$(node_bounds container_bottom_sheet)"
		if [ -z "$htop" ]; then
			log "details $mode: no sheet header"
			continue
		fi
		if [ "$mode" = modern ]; then
			# Scrolling the details above the collapsed sheet shrinks the dock, scrolling back grows it again. A larger
			# font makes sure the test manga's details are longer than the screen.
			adb shell settings put system font_scale 1.3
			sleep 4
			full_shot "$OUT/details/${mode}_1a_large-font.png"
			adb shell input swipe 540 1500 540 700 400
			sleep 1.5
			full_shot "$OUT/details/${mode}_1b_compact.png"
			adb shell input swipe 540 900 540 1200 400
			sleep 1.5
			full_shot "$OUT/details/${mode}_1c_compact-back.png"
			adb shell settings put system font_scale 1.0
			sleep 4
			dump_ui
			read -r hx htop hbottom <<< "$(node_bounds container_bottom_sheet)"
		fi
		# Half open, if the sheet started collapsed.
		adb shell input swipe 540 $((htop + 10)) 540 1300 400
		sleep 2
		full_shot "$OUT/details/${mode}_2_half.png"
		dump_ui
		read -r hx htop hbottom <<< "$(node_bounds container_bottom_sheet)"
		# Fully open, recorded three times slower than normal: the read pill shrinks into the tools pill.
		adb shell settings put global animator_duration_scale 3
		adb shell screenrecord --time-limit 9 --bit-rate 8000000 /sdcard/details-$mode.mp4 &
		REC=$!
		sleep 1
		adb shell input swipe 540 $((htop + 10)) 540 150 350
		sleep 3
		full_shot "$OUT/details/${mode}_3_full.png"
		# Back to half open: the pill grows back. Fully open the handle has faded, so the drag starts on the pills.
		dump_ui
		cp "$TMP/ui.xml" "$OUT/details/${mode}_ui-full.xml"
		read -r tx ttop tbottom <<< "$(node_bounds toolbar)"
		adb shell input swipe 540 $(((ttop + tbottom) / 2)) 540 1500 900
		wait $REC 2> /dev/null
		adb shell settings put global animator_duration_scale 1
		sleep 1
		full_shot "$OUT/details/${mode}_4_back.png"
		adb pull /sdcard/details-$mode.mp4 "$OUT/details/${mode}.mp4" > /dev/null 2>&1
		if [ "$mode" = modern ]; then
			# The read menu open: the read pill split in two.
			dump_ui
			cp "$TMP/ui.xml" "$OUT/details/${mode}_ui-half.xml"
			xy=$(node_xy "$(grep -o 'content-desc="[^"]*"' "$TMP/ui.xml" | grep -m1 -i 'menu' | sed 's/content-desc="//;s/"$//')")
			if [ -n "$xy" ]; then
				adb shell input tap $xy
				sleep 1.5
				full_shot "$OUT/details/${mode}_5_menu.png"
				adb shell input keyevent KEYCODE_BACK
				sleep 1
			fi
		fi
		log "details $mode"
	done
	# Frames of the recordings, for looking at the motion without a video player.
	if command -v ffmpeg > /dev/null; then
		for f in "$OUT"/details/*.mp4; do
			[ -f "$f" ] || continue
			n=$(basename "$f" .mp4)
			mkdir -p "$OUT/details/frames-$n"
			ffmpeg -v error -i "$f" -vf "fps=20,scale=360:-1" "$OUT/details/frames-$n/%03d.png" || true
		done
	fi
fi
# The sources screen (Clio 11.1): the three tabs, a repository link with its confirmation, the extension list of a
# real repository, the repository sheet and a filter dialog, dark and light.
if [ "$IS_LEGACY" = 0 ]; then
	mkdir -p "$OUT/sources"
	SOURCES=$PKG/io.github.landwarderer.futon.settings.sources.manager.SourcesManagerActivity
	# Taps the node with resource id $1 (android:id/button1 is a dialog's positive button).
	tap_id() {
		dump_ui
		local xy
		xy=$(python3 - "$TMP/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
for n in root.iter('node'):
	if (n.get('resource-id') or '') == sys.argv[2] or (n.get('resource-id') or '').endswith(':id/' + sys.argv[2]):
		x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
		print((x1 + x2) // 2, (y1 + y2) // 2)
		break
PY
)
		if [ -z "$xy" ]; then
			log "no node with id '$1'"
			return 1
		fi
		adb shell input tap $xy
	}
	# Taps the first node on screen whose text starts with $1: the tabs next to the shown one are in the tree too.
	tap_visible() {
		dump_ui
		local xy
		xy=$(python3 - "$TMP/ui.xml" "$1" <<'PY'
import re, sys, xml.etree.ElementTree as ET
root = ET.parse(sys.argv[1]).getroot()
width = int(re.findall(r'\d+', root.find('node').get('bounds'))[2])
for n in root.iter('node'):
	text, desc = n.get('text') or '', n.get('content-desc') or ''
	if not (text.startswith(sys.argv[2]) or desc.startswith(sys.argv[2])):
		continue
	x1, y1, x2, y2 = map(int, re.findall(r'\d+', n.get('bounds')))
	if x2 > x1 and y2 > y1 and 0 <= x1 < width:
		print((x1 + x2) // 2, (y1 + y2) // 2)
		break
PY
)
		if [ -z "$xy" ]; then
			log "no visible node '$1'"
			return 1
		fi
		adb shell input tap $xy
	}
	sources_shot() {
		full_shot "$OUT/sources/$1.png"
		log "sources $1"
	}
	# A repository link, as a browser hands it over: the extension tab opens and asks with name, link and key.
	adb shell am force-stop $PKG
	adb shell am start -W -a android.intent.action.VIEW \
		-d "tachiyomi://add-repo?url=https://raw.githubusercontent.com/keiyoushi/extensions/repo/index.min.json" \
		$PKG > /dev/null
	sleep 10
	sources_shot dark_0_repo-confirm
	if tap_id android:id/button1; then
		sleep 15
		sources_shot dark_0_repo-added
	fi
	for theme in dark light; do
		if [ "$theme" = dark ]; then
			adb shell cmd uimode night yes > /dev/null 2>&1
		else
			adb shell cmd uimode night no > /dev/null 2>&1
		fi
		adb shell am force-stop $PKG
		adb shell am start -W -n "$SOURCES" > /dev/null
		sleep 6
		sources_shot "${theme}_1_sources"
		if tap_id button_menu; then
			sleep 1
			sources_shot "${theme}_1b_source-menu"
			adb shell input keyevent KEYCODE_BACK
			sleep 1
		fi
		if tap_visible "Mihon"; then
			sleep 8
			sources_shot "${theme}_2_mihon"
			adb shell input swipe 540 1700 540 700 400
			sleep 2
			sources_shot "${theme}_2b_mihon-scrolled"
			if tap_visible "Language"; then
				sleep 2
				sources_shot "${theme}_2c_language-filter"
				# The search narrows the list; the checks stay.
				if tap_id editText_search; then
					adb shell input text "port"
					sleep 2
					adb shell input keyevent KEYCODE_BACK
					sleep 1
					sources_shot "${theme}_2c2_language-search"
				fi
				adb shell input keyevent KEYCODE_BACK
				sleep 1
			fi
			adb shell input swipe 540 700 540 1900 300
			adb shell input swipe 540 700 540 1900 300
			sleep 1
			if tap_visible "Repositories"; then
				sleep 3
				sources_shot "${theme}_2d_repositories"
				adb shell input keyevent KEYCODE_BACK
				sleep 1
			fi
		fi
		if tap_visible "Kotatsu"; then
			sleep 6
			sources_shot "${theme}_3_kotatsu"
			adb shell input swipe 540 1700 540 700 400
			sleep 2
			sources_shot "${theme}_3b_kotatsu-scrolled"
		fi
	done
	adb shell cmd uimode night yes > /dev/null 2>&1
	# The Explore tab: its toolbar (mode switch, downloads, menu) in the list and the grid view.
	for grid in false true; do
		set_prefs sources_grid=boolean:$grid
		launch 6
		if tap Explore; then
			sleep 6
			sources_shot "explore_grid-$grid"
		fi
	done
	set_prefs sources_grid=remove:
	# Settings > Appearance with the modern chapter dock on: its gap slider right below the switch.
	set_prefs details_pill_dock=boolean:true
	adb shell am force-stop $PKG
	open_settings
	sleep 3
	if scroll_to_and_tap "Appearance" && sleep 2 && scroll_to_and_tap "Chapter dock gap" > /dev/null; then
		sleep 2
		sources_shot "settings_chapter-dock-gap"
	fi
	set_prefs details_pill_dock=remove:
	adb logcat -d > "$OUT/logcat-sources.txt" 2>&1
	adb logcat -c
fi
# Reading statistics (Clio 11.1) over the seeded sessions: the History card in each background and size and in each
# history view, the statistics screen, a title's reading record and the card's settings with its preview, dark and
# light.
if [ "$IS_LEGACY" = 0 ]; then
	mkdir -p "$OUT/stats"
	STATS=$PKG/io.github.landwarderer.futon.stats.ui.StatsActivity
	stats_shot() {
		full_shot "$OUT/stats/$1.png"
		log "stats $1"
	}
	set_prefs stats_on=boolean:true history_view_mode=string:RECENT dock_style=string:FLOATING
	for bg in BLURRED_COVER THEME NONE; do
		for size in NORMAL BAR; do
			set_prefs history_stats_card_background=string:$bg history_stats_card_size=string:$size
			launch 8
			stats_shot "history_${bg}_${size}"
		done
	done
	set_prefs history_stats_card_background=remove: history_stats_card_size=remove:
	for mode in LIST CALENDAR SHELF WHEEL; do
		set_prefs history_view_mode=string:$mode
		launch 8
		stats_shot "history_view_$mode"
	done
	set_prefs history_view_mode=string:RECENT
	for theme in dark light; do
		if [ "$theme" = dark ]; then
			adb shell cmd uimode night yes > /dev/null 2>&1
		else
			adb shell cmd uimode night no > /dev/null 2>&1
			set_prefs history_stats_card_background=string:THEME
			launch 8
			stats_shot "light_history_THEME"
			set_prefs history_stats_card_background=remove:
			launch 8
			stats_shot "light_history_BLURRED_COVER"
		fi
		adb shell am force-stop $PKG
		adb shell am start -W -n "$STATS" > /dev/null
		sleep 6
		stats_shot "${theme}_1_all-time"
		adb shell input swipe 540 1800 540 700 400
		sleep 2
		stats_shot "${theme}_2_all-time-scrolled"
		adb shell input swipe 540 1800 540 700 400
		sleep 2
		stats_shot "${theme}_3_all-time-scrolled"
		adb shell input swipe 540 1800 540 700 400
		sleep 2
		stats_shot "${theme}_4_all-time-end"
		adb shell input swipe 540 600 540 1900 300
		adb shell input swipe 540 600 540 1900 300
		adb shell input swipe 540 600 540 1900 300
		sleep 1
		# All time is the default period; the menu switches to a week.
		if tap_visible "All time"; then
			sleep 1
			stats_shot "${theme}_5_period-menu"
			if tap_visible "Week"; then
				sleep 4
				stats_shot "${theme}_6_week"
				adb shell input swipe 540 1800 540 700 400
				sleep 2
				stats_shot "${theme}_7_week-scrolled"
				adb shell input swipe 540 600 540 1900 300
				adb shell input swipe 540 600 540 1900 300
				sleep 1
			fi
		fi
		if tap_visible "Novels"; then
			sleep 4
			stats_shot "${theme}_8_novels"
		fi
		if tap_visible "Manga"; then
			sleep 4
			stats_shot "${theme}_9_manga"
		fi
		# A title's reading record, from the list of the most read titles.
		if scroll_to_and_tap "Northern Lights"; then
			sleep 3
			stats_shot "${theme}_10_record"
			adb shell input swipe 540 1700 540 500 400
			sleep 2
			stats_shot "${theme}_11_record-scrolled"
			adb shell input keyevent KEYCODE_BACK
			sleep 1
		fi
	done
	adb shell cmd uimode night yes > /dev/null 2>&1
	# The card's settings: its preview follows the chosen background and size; with statistics off it is disabled.
	for state in on off; do
		if [ "$state" = off ]; then
			set_prefs stats_on=boolean:false
		else
			set_prefs history_stats_card_background=string:BLURRED_COVER
		fi
		adb shell am force-stop $PKG
		open_settings
		sleep 3
		if scroll_to_and_tap "Appearance" && sleep 2 && scroll_to_and_tap "History"; then
			sleep 3
			scroll_to_and_tap "Statistics card" > /dev/null
			sleep 2
			stats_shot "settings_${state}"
			if [ "$state" = on ] && scroll_to_and_tap "Size"; then
				sleep 1
				stats_shot "settings_size-dialog"
				if tap_visible "Bar"; then
					sleep 2
					stats_shot "settings_on_bar"
				fi
			fi
		fi
	done
	set_prefs stats_on=remove: history_stats_card_background=remove: history_stats_card_size=remove:
	adb logcat -d > "$OUT/logcat-stats.txt" 2>&1
	adb logcat -c
fi
adb logcat -d > "$OUT/logcat-end.txt" 2>&1
adb shell am force-stop $PKG

# Contact sheets: every dock shot of a group side by side, History and Favorites tab in two columns.
python3 - "$OUT" <<'PY'
import os, sys, collections
from PIL import Image, ImageDraw, ImageFont
out = sys.argv[1]
src = os.path.join(out, 'dock')
groups = collections.OrderedDict()
for f in sorted(os.listdir(src)):
	key = f.split('_')[0]
	groups.setdefault(key, []).append(f)
font = ImageFont.load_default(size=26)
os.makedirs(os.path.join(out, 'sheets'), exist_ok=True)
for key, files in groups.items():
	pairs = collections.OrderedDict()
	for f in files:
		name, _, tab = f[:-4].rpartition('__')
		pairs.setdefault(name or f[:-4], {})[tab or 'shot'] = f
	tw, th = 540, 380
	sheet = Image.new('RGB', (tw * 2 + 10, (th + 34) * len(pairs)), 'white')
	d = ImageDraw.Draw(sheet)
	for row, (name, tabs) in enumerate(pairs.items()):
		y = row * (th + 34)
		d.text((6, y + 2), name, fill='black', font=font)
		for col, f in enumerate(tabs.values()):
			im = Image.open(os.path.join(src, f)).resize((tw, th))
			sheet.paste(im, (col * (tw + 10), y + 32))
	sheet.save(os.path.join(out, 'sheets', f'{key}.png'), optimize=True)
PY
log "done"

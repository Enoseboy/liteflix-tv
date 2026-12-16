#!/usr/bin/env bash
# JDK 17+ and three pinned local test JARs. No external reads unless P2_PROBE_PUBLIC=1.
set -euo pipefail
cd "$(dirname "$0")/.."
deps=${P2_DEPS:-.deps}
out=${P2_OUT:-${TMPDIR:-/tmp}/liteflix-p2-data}
mkdir -p "$out"
run=$(mktemp -d "$out/run.XXXXXX")
mkdir -p "$run"/{classes,tmp,api,dex}
(cd "$deps"; sha256sum --check - <<'CHECKS'
66fdef91e9739348df7a096aa384a5685f4e875584cce89386a7a47251c4d8e9  hamcrest-core-1.3.jar
3cf6cd6892e32e2b4c1c39e0f52f5248a2f5b37646fdfbb79a66b46b618414ed  json-20240303.jar
8e495b634469d64fb8acfa3495a065cbacc8a0fff55ce1e31007be4c16dc57d3  junit-4.13.2.jar
CHECKS
)
p=app/liteflix/tv/data
main=(app/src/main/java/$p/*.java)
tests=(app/src/test/java/$p/*.java)
cp="$deps/json-20240303.jar:$deps/hamcrest-core-1.3.jar:$deps/junit-4.13.2.jar"
javac --release 17 -encoding UTF-8 -Xlint:all -Werror -cp "$cp" -d "$run/classes" "${main[@]}" "${tests[@]}"
specs=()
for file in "${tests[@]}"; do
    if [[ "$file" == *Test.java ]]; then specs+=("app.liteflix.tv.data.$(basename "$file" .java)"); fi
done
jvm=(java -ea -Djava.io.tmpdir="$run/tmp" -cp "$run/classes:$cp")
"${jvm[@]}" org.junit.runner.JUnitCore "${specs[@]}"
if [[ -n "${LITEFLIX_FIXTURES:-}" ]]; then
    "${jvm[@]}" -Xmx96m app.liteflix.tv.data.CatalogSnapshotProbe "$LITEFLIX_FIXTURES"
fi
if [[ -n "${DISCOVERY_PHONE_REF:-}" ]]; then
    TZ=UTC node tools/verify-tv-discovery-parity.cjs \
      "${LITEFLIX_FIXTURES:?use a read-only phone checkout with the pinned commit}" \
      "$DISCOVERY_PHONE_REF" "$run/classes" "$deps/json-20240303.jar" "$run"
fi
if [[ "${P2_PROBE_PUBLIC:-0}" == 1 ]]; then
    "${jvm[@]}" -Xmx96m app.liteflix.tv.data.CatalogSnapshotProbe --check-public
fi
if [[ "${P2_ANDROID_JSON:-0}" == 1 ]]; then
    (cd "$deps"; sha256sum --check - <<'ANDROID'
dfb7bae2f404cfe0b72b4d23944698cb716b7665171812a0a4d0f5926c0fac79  android-json-0.0.20131108.vaadin1.jar
ANDROID
    )
    acp="$deps/android-json-0.0.20131108.vaadin1.jar:$deps/hamcrest-core-1.3.jar:$deps/junit-4.13.2.jar"
    mkdir -p "$run/aosp"
    javac --release 17 -encoding UTF-8 -Xlint:all -Werror -cp "$acp" -d "$run/aosp" "${main[@]}" "${tests[@]}"
    java -ea -Djava.io.tmpdir="$run/tmp" -cp "$run/aosp:$acp" org.junit.runner.JUnitCore "${specs[@]}"
    if [[ -n "${LITEFLIX_FIXTURES:-}" ]]; then
        java -ea -Xmx96m -Djava.io.tmpdir="$run/tmp" -cp "$run/aosp:$acp" app.liteflix.tv.data.CatalogSnapshotProbe "$LITEFLIX_FIXTURES"
    fi
fi
if [[ -n "${ANDROID_HOME:-}" ]]; then
    android="$ANDROID_HOME/platforms/android-36/android.jar"
    javac --release 17 -Xlint:all -Werror -encoding UTF-8 -cp "$android" -d "$run/api" "${main[@]}"
    echo 'Android 36 API compile: PASS'
    d8="$ANDROID_HOME/build-tools/36.0.0/d8"
    if [[ -x "$d8" ]]; then
        "$d8" --lib "$android" --min-api 23 --output "$run/dex" "$run"/api/$p/*.class
        test -s "$run/dex/classes.dex"
        echo 'D8 min-api 23: PASS'
        if [[ "${P2_AUDIT_API:-0}" == 1 ]]; then
            python3 - "$run/dex/classes.dex" <<'PY'
import os,re,subprocess,sys,xml.etree.ElementTree as ET
sdk=os.environ['ANDROID_HOME']; xml=sdk+'/platforms/android-36/data/api-versions.xml'
dex=sys.argv[1]
dump=subprocess.check_output([sdk+'/build-tools/36.0.0/dexdump','-d',dex],text=True)
classes={k.get('name'):k for k in ET.parse(xml).findall('class')}
def since(name,member,visited=()):
 if name not in classes or name in visited: return None
 rec=classes[name]; added=int(rec.get('since','1'))
 for e in rec:
  if e.tag in ('field','method') and e.get('name')==member: return int(e.get('since',str(added)))
 for e in rec:
  if e.tag in ('extends','implements'):
   ret=since(e.get('name'),member,visited+(name,))
   if ret is not None: return max(ret,added)
 return None
refs=set()
for op,cl,name,sig in re.findall(r'\b(invoke-\S+|(?:i|s)(?:get|put)\S*)[^\n]*?\sL((?:android|java|javax|org)/[^;]+);\.([^: ]+):(\S+)',dump):
 refs.add((cl,name+(sig if op.startswith('invoke') else '')))
counts=[(n,k,since(n,k)) for n,k in refs]
print('DEX external methods/fields',len(counts),'highest resolved API',max(v for _,_,v in counts if v is not None))
unknown=[(n,k,v) for n,k,v in counts if v is None or v>23]
if unknown or not counts: raise SystemExit('Unresolved or above API 23: '+str(unknown[:12]))
PY
        fi
    fi
fi


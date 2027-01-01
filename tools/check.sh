#!/bin/zsh
# Builds the mod without running its tests (TESTS=1 runs them all, about 20 minutes), hooks the finished one onto the real game and starts it as early as the game does, alone, with Simple Voice Chat, and together with every mod of the "Fabric 1.21.11" profile.
# No game is started and nothing opens. The real sites: ./gradlew test -Plive=<folder that has Chrome in it>. Pictures: -Ppictures=<folder>
set -u
here="${0:A:h}"; mod="${here:h}"; work=$(mktemp -d -t ophone)
export JAVA_HOME=$(/usr/libexec/java_home -v 21); bin="$JAVA_HOME/bin"
value() { sed -n "s/^$1=//p" "$mod/gradle.properties"; }
game=$(value minecraft_version); jar="$mod/build/libs/$(value archives_base_name)-$(value mod_version).jar"; client="$HOME/.gradle/caches/fabric-loom/$game/minecraft-client.jar"
cd "$mod"; ./gradlew -q -I "$here/classpath.gradle" $([[ -n "${TESTS:-}" ]] && echo build || echo assemble) libraries > "$work/build.txt" 2>&1 || { grep -E 'error|FAILED|Error' "$work/build.txt" | head -20; echo "See $work/build.txt"; exit 1; }
plain=$(sed -n 's/^LIBRARIES //p' "$work/build.txt" | tr ':' '\n' | grep -v 'dev-launch-injector\|fabric-log4j-util' | grep '\.jar$' | grep -v 'minecraft-merged' | tr '\n' ':')
check() { # name, mods
    mkdir -p "$work/$1/mods" "$work/$1/home"; cp "$jar" "$work/$1/mods/"
    for m in "$HOME/Library/Application Support/ModrinthApp/profiles/Fabric 1.21.11/mods/"${~2}.jar(N); do [[ "${m:t}" == ophone-* ]] || cp "$m" "$work/$1/mods/"; done
    (cd "$work/$1" && "$bin/java" -Djava.awt.headless=true -Duser.home="$work/$1/home" -Dfabric.noGui=true -Dfabric.gameJarPath="$client" -cp "$plain" "$here/KnotCheck.java" "$game" "$jar" > "$work/$1.txt" 2>&1)
}
# Also when it's switched off in the profile.
mkdir -p "$work/voice/mods"; for m in "$HOME/Library/Application Support/ModrinthApp/profiles/Fabric 1.21.11/mods/"voicechat-fabric-*(N[1]); do cp "$m" "$work/voice/mods/voicechat.jar"; done
check alone 'fabric-api-*' & check voice 'fabric-api-*' & check profile '*' &
wait
for one in alone voice profile; do
    echo "$one, with $(ls "$work/$one/mods" | wc -l | tr -d ' ') mods: $(grep -hE '^(RESULT|MISSING|FAILED|started)' "$work/$one.txt")"
    grep -q '^RESULT.* 0 problems' "$work/$one.txt" || { tail -15 "$work/$one.txt"; echo "Something's wrong with $one, see $work/$one.txt"; exit 1; }
done
echo "All fine: $jar"

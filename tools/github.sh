#!/bin/zsh
# Puts the version in gradle.properties on GitHub: the code on main, the finished jar as release v<version>.
#   tools/github.sh "What changed"
# Build first. A version that's already there gets its jar replaced. A new repository starts out private.
set -eu
here="${0:A:h:h}"; note=${1:-}
value() { sed -n "s/^$1=//p" "$here/gradle.properties"; }
version=$(value mod_version); jar="$here/build/libs/ophone-$version.jar"
[[ -f $jar ]] || { echo "Not built yet: $jar"; exit 1; }
# macOS clears this by itself. Nothing of git ends up on the Desktop, where iCloud would get in its way.
work=$(mktemp -d -t ophone-github)
owner=$(gh api user --jq .login); full="$owner/ophone"
gh repo view "$full" > /dev/null 2>&1 || gh repo create "$full" --private > /dev/null
gh repo clone "$full" "$work/repo" -- -q 2> /dev/null; cd "$work/repo"
git symbolic-ref HEAD refs/heads/main
git config user.name "$owner"; git config user.email "$(gh api user --jq '"\(.id)+\(.login)@users.noreply.github.com"')"
rsync -a --delete --exclude .git --exclude build --exclude .gradle --exclude .DS_Store --exclude $'Icon\r' --exclude '* [0-9].*' "$here/" ./
print -l build/ .gradle/ .idea/ '*.iml' .DS_Store > .gitignore
git add -A
git diff --cached --quiet || git commit -q -m "oPhone $version${note:+: $note}" -m "Co-Authored-By: Claude Opus 5.6 <noreply@anthropic.com>"
git push -q origin main
if gh release view "v$version" > /dev/null 2>&1; then gh release upload "v$version" "$jar" --clobber
else gh release create "v$version" "$jar" --title "oPhone $version" --notes "" --target main > /dev/null; fi
gh release view "v$version" --json url,assets --jq '.url, (.assets[] | "  \(.name)  \(.size)")'

#!/usr/bin/env bash
# Packs the references a screenshot lane recorded or changed under the given directories into one
# archive, so the commit job can apply every lane's references without one lane's unchanged copy
# overwriting another lane's new image.
set -euo pipefail

archive="$1"
shift
git ls-files --modified --others --exclude-standard -z -- "$@" | tar --null -cf "$archive" --files-from=-
printf 'Packed %d recorded references into %s\n' "$(tar -tf "$archive" | wc -l)" "$archive"

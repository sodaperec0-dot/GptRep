#!/usr/bin/env bash
# Local-only deterministic audit, no publishing or external API calls.
set -euo pipefail
cd "$(dirname "$0")/.."
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
mapfile -t common < <(find shared/src/commonMain -name '*.kt' | sort)
kotlinc "${common[@]}" scripts/*smoke.kt scripts/audit-regression.kt scripts/refinement-shared.kt -include-runtime -d "$work/shared.jar"
for cls in Audit_regressionKt Aurora2_smokeKt Homework_identity_smokeKt Lesson_teacher_smokeKt Mark_weight_smokeKt Shared_smokeKt Refinement_sharedKt Visual_motion_smokeKt Fluid_smokeKt Prism_smokeKt Snow_smokeKt Connect_smokeKt; do
  java -cp "$work/shared.jar" "$cls"
done
kotlinc shared/src/commonMain/kotlin/ru/mesh/expressive/shared/FamilySelection.kt app/src/main/java/ru/mesh/expressive/data/repository/FamilyReadGate.kt scripts/family-connect-test.kt -include-runtime -d "$work/family.jar"
java -jar "$work/family.jar"
python3 scripts/audit-android-offline.py
python3 scripts/test_audit_version.py
(cd server/vip && python3 -m unittest discover -v)

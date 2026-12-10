#!/usr/bin/env python3
"""Run selected platform-independent Android tests with JVM Kotlin assertions.
Does not test Gson, Android APIs, Compose, instrumentation, or Gradle. A compile-only
Gson compile-only types and exact existing pagination DTO replace unavailable dependencies.
Any use of Gson JSON behavior throws rather than simulating a successful result.
Production sources and normal Gradle tests are never rewritten by this runner.
"""
from pathlib import Path
import re, subprocess, tempfile, shutil, os
ROOT=Path(__file__).resolve().parent.parent
MAIN=ROOT/'app/src/main/java/ru/mesh/expressive'
TEST=ROOT/'app/src/test/java/ru/mesh/expressive'
KOTLIN=Path(shutil.which('kotlinc')).resolve().parent.parent
TEST_JAR=KOTLIN/'lib/kotlin-test.jar'
classes=['util/DateUtilsTest','util/MarkCalculatorEngineTest','util/WeeklyMarksTest','util/SchoolDayDesignTest','util/DashboardDatesTest','util/DiaryToolsTest','ui/layout/DashboardLayoutTest']
with tempfile.TemporaryDirectory() as d:
    d=Path(d)
    (d/'ComposeStub.kt').write_text('package androidx.compose.runtime\nfun <T> staticCompositionLocalOf(factory: () -> T): T = factory()\n')
    (d/'SerializedName.kt').write_text('package com.google.gson.annotations\nannotation class SerializedName(val value: String, val alternate: Array<String> = [])\n')
    (d/'JsonElement.kt').write_text("""package com.google.gson
open class JsonElement {
    val isJsonNull: Boolean get() = error("Gson unavailable")
    val isJsonPrimitive: Boolean get() = error("Gson unavailable")
    val isJsonObject: Boolean get() = error("Gson unavailable")
    val asJsonPrimitive: JsonPrimitive get() = error("Gson unavailable")
    val asJsonObject: JsonObject get() = error("Gson unavailable")
    val asString: String get() = error("Gson unavailable")
}
class JsonPrimitive: JsonElement() { val isString: Boolean get() = error("Gson unavailable") }
class JsonObject: JsonElement() { fun get(name: String): JsonElement? = error("Gson unavailable") }
""")
    api=(MAIN/'data/remote/MeshApiService.kt').read_text()
    dto=api[api.index('data class RewardsPaginationDTO('):api.index('data class RewardsFiltersDTO(')]
    (d/'Pagination.kt').write_text('package ru.mesh.expressive.data.remote\nimport com.google.gson.annotations.SerializedName\n'+dto)
    invocations=[]
    for name in classes:
        content=(TEST/(name+'.kt')).read_text()
        package=re.search(r'^package (\S+)',content,re.M).group(1)
        klass=name.split('/')[-1]
        methods=re.findall(r'@Test\s+fun\s+(`[^`]+`|\w+)\s*\(',content)
        for method in methods:
            invocations.append(f'case("{klass}.{method.strip("`")}") {{ {package}.{klass}().{method}() }}')
        content=content.replace('import org.junit.Test','').replace('import org.junit.Assert.','import kotlin.test.').replace('@Test','')
        (d/(klass+'.kt')).write_text(content)
    (d/'Runner.kt').write_text('''fun main() {
var passed=0; var failed=0
fun case(name:String, body:()->Unit) { try {body(); passed++; println("PASS $name")} catch(e:Throwable) {failed++; println("FAIL $name: ${e.message}")} }
'''+ '\n'.join(invocations)+'''\nprintln("TOTAL ${passed+failed} PASS $passed FAIL $failed"); check(failed==0)
}\n''')
    sources=[MAIN/'data/model/MeshModels.kt',MAIN/'data/model/PersonalStudyNote.kt']+[MAIN/'util'/f'{n}.kt' for n in ['DateUtils','MarkCalculatorEngine','WeeklyMarks','UpcomingLesson','DashboardDates','DiaryTools','StudyReminderTiming','DashboardPeriodAverage']]+list((ROOT/'shared/src/commonMain').rglob('*.kt'))+list(d.glob('*.kt'))
    sources.append(MAIN/'ui/theme/UiCustomization.kt')
    refinement=ROOT/'scripts/refinement-regression.kt'
    if refinement.exists(): sources.append(refinement)
    visual=ROOT/'scripts/visual-android.kt'
    if visual.exists(): sources.append(visual)
    extra=ROOT/'scripts/audit-android-boundaries.kt'
    # Additional standalone boundary tests share the same real sources.
    if extra.exists(): sources.append(extra)
    subprocess.run(['kotlinc',*map(str,sources),'-cp',str(TEST_JAR),'-include-runtime','-d',str(d/'test.jar')],check=True)
    cp=os.pathsep.join([str(d/'test.jar'),str(TEST_JAR)])
    results=[subprocess.run(['java','-cp',cp,'RunnerKt']).returncode]
    if extra.exists(): results.append(subprocess.run(['java','-cp',cp,'Audit_android_boundariesKt']).returncode)
    if refinement.exists(): results.append(subprocess.run(['java','-cp',cp,'Refinement_regressionKt']).returncode)
    if visual.exists(): results.append(subprocess.run(['java','-cp',cp,'Visual_androidKt']).returncode)
    raise SystemExit(1 if any(results) else 0)

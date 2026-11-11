package app.notesphere.core.model

import java.util.UUID

fun newId(): String = UUID.randomUUID().toString().replace("-", "").take(16)

/** Clock indirection so tests are deterministic. */
fun interface Clock { fun now(): Long; companion object { val System = Clock { java.lang.System.currentTimeMillis() } } }

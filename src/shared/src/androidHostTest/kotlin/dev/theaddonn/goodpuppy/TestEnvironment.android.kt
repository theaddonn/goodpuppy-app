package dev.theaddonn.goodpuppy

actual fun testEnvironment(name: String): String? = System.getenv(name)

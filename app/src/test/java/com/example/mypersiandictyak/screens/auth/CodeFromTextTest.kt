package com.example.mypersiandictyak.screens.auth

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CodeFromTextTest {
    @Test fun plain() = assertEquals("123456", codeFromText("123456"))
    @Test fun eightDigits() = assertEquals("12345678", codeFromText(" 12345678\n"))
    @Test fun insideLetter() = assertEquals("048213", codeFromText("Frahang 2026: your code is 048213. Valid for 60 min"))
    @Test fun withSpaces() = assertEquals("123456", codeFromText("123 456"))
    @Test fun persianDigits() = assertEquals("123456", codeFromText("۱۲۳۴۵۶"))
    @Test fun noCode() { assertNull(codeFromText("hello")); assertNull(codeFromText("")); assertNull(codeFromText("1234567890123")) }
}

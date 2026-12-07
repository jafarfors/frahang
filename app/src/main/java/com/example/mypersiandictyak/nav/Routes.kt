package com.example.mypersiandictyak.nav

import kotlinx.serialization.Serializable

// ── Верхний уровень ──────────────────────────────────────────────────────────
@Serializable object Onboarding
@Serializable object SignIn
@Serializable object SignUp
@Serializable object ForgotPassword

enum class CodePurpose { SIGN_UP, RESET_PASSWORD }
@Serializable data class ConfirmCode(val email: String, val purpose: CodePurpose)

// fromProfile = смена пароля из профиля (пользователь уже вошёл)
@Serializable data class ResetPassword(val fromProfile: Boolean = false)
@Serializable data class ResetSuccess(val fromProfile: Boolean = false)

@Serializable object Main

// ── Внутри Main (нижнее меню) ────────────────────────────────────────────────
@Serializable object SearchTab
@Serializable object FeaturedTab
@Serializable object ProfileTab
@Serializable object SettingsTab
@Serializable data class WordDetail(val id: Long)

// ── Роли ─────────────────────────────────────────────────────────────────────
@Serializable data class ReportWord(val id: Long)
@Serializable data class Proposal(val id: Long = -1)   // -1: новое слово
@Serializable object RoleRequest
@Serializable object SentHistory
@Serializable object Notifications

// ── Участие: справка, задания, рейтинг ───────────────────────────────────────
@Serializable object WritingGuide
@Serializable object Tasks
@Serializable data class TaskGame(val addEnglish: Boolean)   // false: проверить слово, true: добавить английский перевод
@Serializable object RatingBoard

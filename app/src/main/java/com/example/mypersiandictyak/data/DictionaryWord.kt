package com.example.mypersiandictyak.data

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class DictionaryWord(
    val id: Long,
    @SerialName("persian_fa") val persianFa: String? = null,
    @SerialName("persian_la") val persianLa: String? = null,
    @SerialName("synonyms_per_la") val synonymsPerLa: List<String>? = null,
    @SerialName("synonyms_per_fa") val synonymsPerFa: List<String>? = null,
    @SerialName("synonyms_non_persian_la") val synonymsNonPersianLa: List<String>? = null,
    @SerialName("synonyms_non_persian_fa") val synonymsNonPersianFa: List<String>? = null,
    val english: String? = null,
    @SerialName("synonyms_en") val synonymsEn: List<String>? = null,
    val russian: String? = null,
    @SerialName("synonyms_ru") val synonymsRu: List<String>? = null,
    @SerialName("examples_per_la") val examplesPerLa: List<String>? = null,
    @SerialName("examples_per_fa") val examplesPerFa: List<String>? = null,
    @SerialName("examples_en") val examplesEn: List<String>? = null,
    @SerialName("examples_ru") val examplesRu: List<String>? = null,
    @SerialName("persian_tg") val persianTg: String? = null,
    @SerialName("synonyms_per_tg") val synonymsPerTg: List<String>? = null,
    @SerialName("synonyms_non_persian_tg") val synonymsNonPersianTg: List<String>? = null,
    @SerialName("examples_per_tg") val examplesPerTg: List<String>? = null,
    val german: String? = null,
    @SerialName("synonyms_de") val synonymsDe: List<String>? = null,
)

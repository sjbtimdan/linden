package org.sjbtimdan.linden.model

import io.kotest.core.spec.style.StringSpec
import io.kotest.matchers.shouldBe
import io.kotest.matchers.shouldNotBe

class CategoryClassificationTest : StringSpec({
    "CategoryClassification has two values: Need and Want" {
        CategoryClassification.values().shouldBe(listOf(CategoryClassification.Need, CategoryClassification.Want))
    }

    "Need and Want are distinct" {
        CategoryClassification.Need shouldNotBe CategoryClassification.Want
    }
})

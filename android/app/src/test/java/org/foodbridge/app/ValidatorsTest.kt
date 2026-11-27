package org.foodbridge.app

import org.foodbridge.app.core.util.Validators
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class ValidatorsTest {

    @Test
    fun conditionalFssaiEnforcesFourteenDigitsOnlyForBusinessAndOrg() {
        assertNull(Validators.validateConditionalFssai("INDIVIDUAL", ""))
        assertNotNull(Validators.validateConditionalFssai("BUSINESS", "12345"))
        assertNotNull(Validators.validateConditionalFssai("ORGANIZATION", "999"))
        assertNull(Validators.validateConditionalFssai("BUSINESS", "11322007000888"))
        assertNull(Validators.validateConditionalFssai("ORGANIZATION", "1132-2007-000555"))
    }

    @Test
    fun phoneEmailAndQuantityValidatorsCatchMalformedInputs() {
        assertNotNull(Validators.validatePhoneNumber("123"))
        assertNull(Validators.validatePhoneNumber("+919847011111"))

        assertNull(Validators.validateOptionalEmail(""))
        assertNotNull(Validators.validateOptionalEmail("invalid-email"))
        assertNull(Validators.validateOptionalEmail("donor@foodbridge.in"))

        assertNotNull(Validators.validatePositiveQuantity("0"))
        assertNotNull(Validators.validatePositiveQuantity("50", maxAllowed = 30.0))
        assertNull(Validators.validatePositiveQuantity("25", maxAllowed = 30.0))

        assertNotNull(Validators.validateConsumeWindowHours(0.25))
        assertNull(Validators.validateConsumeWindowHours(2.0))
    }
}

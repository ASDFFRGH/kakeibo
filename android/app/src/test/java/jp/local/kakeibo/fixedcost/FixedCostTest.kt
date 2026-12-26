package jp.local.kakeibo.fixedcost

import com.google.gson.GsonBuilder
import com.google.gson.JsonParser
import jp.local.kakeibo.data.ExpenseEntity
import jp.local.kakeibo.data.TransactionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DateTimeException
import java.time.LocalDate
import java.time.YearMonth

class FixedCostTest {
    @Test
    fun expenseIdIsStableAndScopedByItemAndMonth() {
        val cost = cost("rent", "2026-01", 80_000, 31)

        assertEquals("d755846b-1d28-3d11-922f-aeb452290864", cost.expenseId(ym(2026, 2)))
        assertNotEquals(cost.expenseId(ym(2026, 2)), cost("other", "2026-01", 80_000, 31).expenseId(ym(2026, 2)))
        assertNotEquals(cost.expenseId(ym(2026, 2)), cost.expenseId(ym(2026, 3)))
    }

    @Test
    fun previousMonthIsPrioritizedAndVariableCurrentMonthWaits() {
        val variable = cost("water", "2026-01", null, null)
        val fixed = cost("rent", "2026-01", 80_000, 25)
        val currentFixed = cost("phone", "2026-02", 3_000, 10)
        val current = ym(2026, 2)

        val candidate = nextPayment(listOf(variable, fixed, currentFixed), current, emptyMap(), emptySet())

        assertEquals(variable.id, candidate?.cost?.id)
        assertEquals(ym(2026, 1), candidate?.month)
        val variablePayment = expense(variable.expenseId(ym(2026, 1)), ym(2026, 1), 1_234)
        val fixedCandidate = nextPayment(
            listOf(variable, fixed, currentFixed),
            current,
            mapOf(variablePayment.uuid to variablePayment),
            emptySet(),
        )
        assertEquals(fixed.id, fixedCandidate?.cost?.id)
        assertEquals(ym(2026, 1), fixedCandidate?.month)
        assertNull(nextPayment(listOf(variable), current, mapOf(variablePayment.uuid to variablePayment), emptySet()))
    }

    @Test
    fun nextPaymentRequiresStartedActiveCosts() {
        val notStarted = cost("later", "2026-03", 1_000, 1)
        val inactive = cost("paused", "2026-01", 2_000, 1, active = false)

        assertNull(nextPayment(listOf(notStarted, inactive), ym(2026, 2), emptyMap(), emptySet()))
        assertTrue(notStarted.startsBy(ym(2026, 3)))
        assertFalse(inactive.active)
    }

    @Test
    fun futureJanuaryStartHasNoDecemberWarningThenCarriesVariableJanuaryIntoFebruary() {
        val fixed = cost("future-rent", "2027-01", 80_000, 25)
        val variable = cost("future-water", "2027-01", null, null)
        val december = ym(2026, 12)
        val january = ym(2027, 1)
        val february = ym(2027, 2)

        assertNull(nextPayment(listOf(fixed, variable), december, emptyMap(), emptySet()))
        assertEquals(fixed.id, nextPayment(listOf(fixed, variable), january, emptyMap(), emptySet())?.cost?.id)

        val januaryFixed = expense(fixed.expenseId(january), january, 80_000)
        assertNull(nextPayment(listOf(fixed, variable), january, mapOf(januaryFixed.uuid to januaryFixed), emptySet()))

        val januaryVariableCandidate = nextPayment(
            listOf(fixed, variable),
            february,
            mapOf(januaryFixed.uuid to januaryFixed),
            emptySet(),
        )
        assertEquals(variable.id, januaryVariableCandidate?.cost?.id)
        assertEquals(january, januaryVariableCandidate?.month)

        val januaryVariable = expense(variable.expenseId(january), january, 2_000)
        val februaryFixed = expense(fixed.expenseId(february), february, 80_000)
        assertNull(
            nextPayment(
                listOf(fixed, variable),
                february,
                mapOf(
                    januaryFixed.uuid to januaryFixed,
                    januaryVariable.uuid to januaryVariable,
                    februaryFixed.uuid to februaryFixed,
                ),
                emptySet(),
            ),
        )
    }

    @Test
    fun futureSettingsAreEditableButCannotBeRecordedEarly() {
        val december = ym(2026, 12)
        val january = december.plusMonths(1)
        val fixed = cost("rent", "2027-01", 80_000, 25)
        val variable = cost("power", "2027-01", null, null)
        val costs = listOf(fixed, variable)

        assertEquals(costs, costsForMonth(costs, december, december, emptyMap()))
        assertTrue(costsForMonth(costs, december.minusMonths(1), december, emptyMap()).isEmpty())
        costs.forEach { cost ->
            cost.validate()
            assertThrows(IllegalArgumentException::class.java) {
                PaymentCandidate(cost, december).validatePayment(december.atDay(25), 80_000, december)
            }
            val first = PaymentCandidate(cost, january)
            assertThrows(IllegalArgumentException::class.java) {
                first.validatePayment(january.atDay(25), 80_000, december)
            }
            first.validatePayment(january.atDay(25), 80_000, january)
        }
    }

    @Test
    fun movingStartMonthLaterKeepsHistoricalPaymentVisible() {
        val original = cost("future-rent", "2027-01", 80_000, 25)
        val moved = original.copy(startMonth = "2027-02")
        val january = ym(2027, 1)
        val payment = expense(original.expenseId(january), january, 80_000)

        assertEquals(payment.uuid, moved.expenseId(january))
        assertEquals(
            listOf(moved),
            costsForMonth(listOf(moved), january, ym(2027, 2), mapOf(payment.uuid to payment)),
        )
    }

    @Test
    fun januaryDeferralUsesDecemberKeyAndDoesNotLeakAcrossMonths() {
        val cost = cost("rent", "2025-01", 80_000, 31)
        val december = cost.expenseId(ym(2025, 12))
        val january = cost.expenseId(ym(2026, 1))

        assertNotEquals(december, january)
        assertEquals(cost, nextPayment(listOf(cost), ym(2026, 1), emptyMap(), setOf(january))?.cost)
        assertEquals(ym(2025, 12), nextPayment(listOf(cost), ym(2026, 1), emptyMap(), setOf(january))?.month)
        assertEquals(ym(2026, 1), nextPayment(listOf(cost), ym(2026, 1), emptyMap(), setOf(december))?.month)
    }

    @Test
    fun currentMonthPaymentDoesNotClearMissedPreviousVariablePayment() {
        val cost = cost("water", "2026-01", null, null)
        val previous = ym(2026, 1)
        val current = ym(2026, 2)
        val currentPayment = expense(cost.expenseId(current), current, 2_000)

        val candidate = nextPayment(listOf(cost), current, mapOf(currentPayment.uuid to currentPayment), emptySet())

        assertEquals(cost.id, candidate?.cost?.id)
        assertEquals(previous, candidate?.month)
        assertNotEquals(currentPayment.uuid, candidate?.uuid)
    }

    @Test
    fun unrelatedExpenseOrDifferentItemDoesNotSatisfyCandidate() {
        val rent = cost("rent", "2026-01", null, null)
        val other = cost("other", "2026-01", null, null)
        val month = ym(2026, 1)
        val unrelated = expense("manual", month, 80_000).copy(memo = "rent")
        val otherPayment = expense(other.expenseId(month), month, 80_000)

        val candidate = nextPayment(
            listOf(rent, other),
            month.plusMonths(1),
            mapOf(unrelated.uuid to unrelated, otherPayment.uuid to otherPayment),
            emptySet(),
        )

        assertEquals(PaymentCandidate(rent, month), candidate)
    }

    @Test
    fun recreatingDeletedCostWithSameNameDoesNotInheritPaymentsOrDeferrals() {
        val current = ym(2027, 2)
        val previous = current.minusMonths(1)
        val deleted = FixedCost("old", "電気代", "utilities", "2027-01", null, null)
        val paid = expense(deleted.expenseId(previous), previous, 6_280).copy(memo = deleted.name)
        val payments = mapOf(paid.uuid to paid)
        val deferred = setOf(deleted.expenseId(previous))
        assertNull(nextPayment(emptyList(), current, payments, emptySet()))
        assertTrue(costsForMonth(emptyList(), previous, current, payments).isEmpty())

        val recreated = deleted.copy(id = "new")
        val reminder = nextPayment(listOf(recreated), current, payments, deferred)
        assertEquals(PaymentCandidate(recreated, previous), reminder)
        assertNotEquals(paid.uuid, reminder?.uuid)
    }

    @Test
    fun renamingItemKeepsPaymentUuidWhenStableIdIsRetained() {
        val original = FixedCost("rent", "家賃", "category", "2026-01", 80_000, 25)
        val renamed = original.copy(name = "住居費")

        assertEquals(original.expenseId(ym(2026, 2)), renamed.expenseId(ym(2026, 2)))
    }

    @Test
    fun variablePaymentRejectsZeroButAcceptsPositiveAmountInMonth() {
        val candidate = PaymentCandidate(cost("water", "2026-01", null, null), ym(2026, 2))

        assertThrows(IllegalArgumentException::class.java) {
            candidate.validatePayment(LocalDate.of(2026, 2, 1), 0, candidate.month)
        }
        candidate.validatePayment(LocalDate.of(2026, 2, 1), 1, candidate.month)
    }

    @Test
    fun paidExpenseIsSkippedButTrashedAndRestoredStatusesAreDistinct() {
        val cost = cost("rent", "2026-02", 80_000, 25)
        val month = ym(2026, 2)
        val paid = expense(cost.expenseId(month), month, 80_000)
        val trashed = paid.copy(deletedAt = "2026-02-26T00:00:00Z")

        assertNull(nextPayment(listOf(cost), month, mapOf(paid.uuid to paid), emptySet()))
        assertEquals(cost.id, nextPayment(listOf(cost), month, mapOf(trashed.uuid to trashed), emptySet())?.cost?.id)
        assertNull(nextPayment(listOf(cost), month, mapOf(paid.uuid to trashed.copy(deletedAt = null)), emptySet()))
    }

    @Test
    fun fixedDatesClampLeapFebruaryAndMonthEnd() {
        assertEquals(LocalDate.of(2028, 2, 29), cost("rent", "2028-01", 80_000, 31).dueDate(ym(2028, 2)))
        assertEquals(LocalDate.of(2028, 3, 31), cost("rent", "2028-01", 80_000, 31).dueDate(ym(2028, 3)))
        assertEquals(LocalDate.of(2028, 2, 29), cost("rent", "2028-01", 80_000, null).dueDate(ym(2028, 2)))
        assertEquals(LocalDate.of(2026, 4, 30), cost("rent", "2026-01", 80_000, 31).dueDate(ym(2026, 4)))
        assertEquals(LocalDate.of(2026, 3, 31), cost("rent", "2026-01", 80_000, 31).dueDate(ym(2026, 3)))
        assertEquals(LocalDate.of(2027, 2, 28), cost("rent", "2027-01", 80_000, 31).dueDate(ym(2027, 2)))
        assertEquals(LocalDate.of(2027, 3, 31), cost("rent", "2027-01", 80_000, 31).dueDate(ym(2027, 3)))
    }

    @Test
    fun fixedCostValidationRejectsBoundaryAndMalformedInputs() {
        listOf(
            cost("zero", "2026-01", 0, 1),
            cost("day-zero", "2026-01", 1_000, 0),
            cost("day-too-large", "2026-01", 1_000, 32),
            cost("variable-with-day", "2026-01", null, 1),
            FixedCost("blank-name", "  家賃", "category", "2026-01", 1_000, 1),
            FixedCost("blank-category", "家賃", "  ", "2026-01", 1_000, 1),
        ).forEach { invalid ->
            assertThrows(IllegalArgumentException::class.java) { invalid.validate() }
        }
        assertThrows(DateTimeException::class.java) {
            cost("bad-month", "2026-13", 1_000, 1).validate()
        }
        cost("month-end", "2026-01", 1_000, null).validate()
    }

    @Test
    fun fixedPaymentRejectsStaleDateOrAmount() {
        val candidate = PaymentCandidate(cost("rent", "2026-01", 80_000, 25), ym(2026, 2))

        assertThrows(IllegalArgumentException::class.java) {
            candidate.validatePayment(LocalDate.of(2026, 2, 24), 80_000, candidate.month)
        }
        assertThrows(IllegalArgumentException::class.java) {
            candidate.validatePayment(LocalDate.of(2026, 2, 25), 79_999, candidate.month)
        }
        assertThrows(IllegalArgumentException::class.java) {
            candidate.validatePayment(LocalDate.of(2026, 3, 25), 80_000, candidate.month)
        }
    }

    @Test
    fun generatedExpenseUsesOnlyExistingSyncJsonKeys() {
        val cost = cost("rent", "2026-01", 80_000, 25)
        val expense = expense(cost.expenseId(ym(2026, 2)), ym(2026, 2), 80_000)
        val json = GsonBuilder().excludeFieldsWithoutExposeAnnotation().create().toJson(expense)
        val keys = JsonParser.parseString(json).asJsonObject.keySet()

        assertEquals(
            setOf("uuid", "date", "amount", "type", "category_uuid", "memo", "created_at", "updated_at"),
            keys,
        )
        assertFalse("is_synced" in keys)
        assertFalse("fixed_cost_id" in keys)
        assertFalse("definition" in keys)
    }

    private fun cost(id: String, start: String, amount: Long?, day: Int?, active: Boolean = true) =
        FixedCost(id, id, "category", start, amount, day, active)

    private fun expense(uuid: String, month: YearMonth, amount: Long, deletedAt: String? = null) =
        ExpenseEntity(
            uuid = uuid,
            date = month.atDay(1).toString(),
            amount = amount,
            type = TransactionType.EXPENSE,
            categoryUuid = "category",
            memo = "",
            createdAt = "2026-02-01T00:00:00Z",
            updatedAt = "2026-02-01T00:00:00Z",
            deletedAt = deletedAt,
        )

    private fun ym(year: Int, month: Int) = YearMonth.of(year, month)
}

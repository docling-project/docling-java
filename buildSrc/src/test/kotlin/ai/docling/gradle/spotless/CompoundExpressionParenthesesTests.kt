package ai.docling.gradle.spotless

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test
import org.junit.jupiter.params.ParameterizedTest
import org.junit.jupiter.params.provider.Arguments
import org.junit.jupiter.params.provider.MethodSource

class CompoundExpressionParenthesesTests {
  private fun check(source: String, expected: String) {
    val formatted = CompoundExpressionParentheses.format(source)
    assertThat(formatted).isEqualTo(expected)
    assertThat(CompoundExpressionParentheses.format(formatted)).isEqualTo(formatted)
  }

  @ParameterizedTest(name = "[{index}] {0}")
  @MethodSource("expressionCases")
  fun wrapsOnlyImmediateOperandsAndTernaryConditions(input: String, expected: String) {
    check("class A { Object x = $input; }", "class A { Object x = $expected; }")
  }

  @Test
  fun preservesNonExpressionText() {
    val quotes = "\"\"\""
    val source = """
      class A {
        List<? extends String> values;
        String text = "a != b && c";
        String block = $quotes
          a < b || c ? d : e
          $quotes;
        // a != b && c
        boolean actual = a != b && c;
      }
    """.trimIndent()
    check(source, source.replace("actual = a != b", "actual = (a != b)"))
  }

  @Test
  fun reportsInvalidSource() {
    assertThatThrownBy { CompoundExpressionParentheses.format("class {") }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("Parse error")
  }

  companion object {
    @JvmStatic
    private fun expressionCases() = listOf(
      Arguments.of("a < b && b <= c || c > d && d >= e", "(a < b) && (b <= c) || (c > d) && (d >= e)"),
      Arguments.of("a == b || b != c ? x : y", "((a == b) || (b != c)) ? x : y"),
      Arguments.of("a && b ? a != c ? x : y : z", "(a && b) ? (a != c) ? x : y : z"),
      Arguments.of("a instanceof String s && !s.isEmpty()", "(a instanceof String s) && !s.isEmpty()"),
      Arguments.of("(a < b) && accept(c == d) ? x : y", "((a < b) && accept(c == d)) ? x : y"),
      Arguments.of("enabled ? x : y", "enabled ? x : y"),
      Arguments.of("a\t!= b /* operand */ &&\n\t c < d", "(a\t!= b) /* operand */ &&\n\t (c < d)")
    )
  }
}

package ai.docling.gradle.spotless

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class CompoundExpressionParenthesesTests {
  private fun check(source: String, expected: String) {
    val formatted = CompoundExpressionParentheses.format(source)
    assertThat(formatted).isEqualTo(expected)
    assertThat(CompoundExpressionParentheses.format(formatted)).isEqualTo(formatted)
  }

  @Test
  fun wrapsOnlyImmediateOperandsAndTernaryConditions() {
    val cases = listOf(
      "a < b && b <= c || c > d && d >= e" to "(a < b) && (b <= c) || (c > d) && (d >= e)",
      "a == b || b != c ? x : y" to "((a == b) || (b != c)) ? x : y",
      "a && b ? a != c ? x : y : z" to "(a && b) ? (a != c) ? x : y : z",
      "a instanceof String s && !s.isEmpty()" to "(a instanceof String s) && !s.isEmpty()",
      "(a < b) && accept(c == d) ? x : y" to "((a < b) && accept(c == d)) ? x : y",
      "enabled ? x : y" to "enabled ? x : y",
      "a\t!= b /* operand */ &&\n\t c < d" to "(a\t!= b) /* operand */ &&\n\t (c < d)"
    )
    for ((input, expected) in cases) {
      check("class A { Object x = $input; }", "class A { Object x = $expected; }")
    }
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
}

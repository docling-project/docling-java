package ai.docling.gradle.spotless

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.ObjectOutputStream

import org.assertj.core.api.Assertions.assertThat
import org.assertj.core.api.Assertions.assertThatCode
import org.assertj.core.api.Assertions.assertThatThrownBy
import org.junit.jupiter.api.Test

class BlankLinesAroundBlockStatementsTests {
  @Test
  fun separatesBlockStatementsFromTheStatementsAroundThem() {
    val source = """
      class A {
        Object serialize(Object item) {
          Object meta = null;
          if (item != null) {
            Object candidate = item.toString();
            if (candidate != null) {
              meta = candidate;
            }
          }
          for (int i = 0; i < 3; i++) {
            meta = i;
          }
          return meta;
        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(
      """
      class A {
        Object serialize(Object item) {
          Object meta = null;

          if (item != null) {
            Object candidate = item.toString();

            if (candidate != null) {
              meta = candidate;
            }
          }

          for (int i = 0; i < 3; i++) {
            meta = i;
          }

          return meta;
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun removesBlankLinesBetweenABlockStatementAndTheEnclosingBraces() {
    val source = """
      class A {
        void run(boolean ready) {

          if (ready) {
            run(false);
          }

        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(
      """
      class A {
        void run(boolean ready) {
          if (ready) {
            run(false);
          }
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun keepsBlankLinesAtTheEdgesOfABlockWhenTheStatementThereIsNotABlockStatement() {
    val source = """
      class A {
        void run() {

          run();

        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(source)
  }

  @Test
  fun leavesTextBlocksUnchanged() {
    // the text blocks hold the examples from the review of #859: braces around a blank line
    val quotes = "\"\"\""
    val source = """
      class A {
        String json(boolean ready) {
          String code = $quotes
              {

              if (ready) {}
              }
              $quotes;
          if (ready) {
            return $quotes
                {
                  "value": 1

                }
                $quotes;
          }
          return code;
        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(
      """
      class A {
        String json(boolean ready) {
          String code = $quotes
              {

              if (ready) {}
              }
              $quotes;

          if (ready) {
            return $quotes
                {
                  "value": 1

                }
                $quotes;
          }

          return code;
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun leavesBlankLinesInCommentsUnchanged() {
    val source = """
      class A {
        void run(boolean ready) {
          if (ready) {
            run(false);
          }
          /*
          if (ready) {

          }

          */
        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(source)
  }

  @Test
  fun keepsACommentWithTheStatementItDescribes() {
    val source = """
      class A {
        void run(boolean ready) {
          run(ready);
          // only when ready
          if (ready) {
            run(false);
          }
        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(
      """
      class A {
        void run(boolean ready) {
          run(ready);

          // only when ready
          if (ready) {
            run(false);
          }
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun separatesBlockStatementsInAColonStyleCase() {
    val source = """
      class A {
        void run(int i, boolean ready) {
          switch (i) {
            case 1:
              run(i, false);
              if (ready) {
                run(i, false);
              }
              break;
            default:
              run(i, false);
          }
        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(
      """
      class A {
        void run(int i, boolean ready) {
          switch (i) {
            case 1:
              run(i, false);

              if (ready) {
                run(i, false);
              }

              break;
            default:
              run(i, false);
          }
        }
      }
      """.trimIndent(),
    )
  }

  @Test
  fun insertsTheBlankLineAfterABlockCommentThatStartsOnThePreviousStatement() {
    // JavaParser doesn't attach the block comment to a statement, see the review of #859
    val source = """
      class A {
        void run(boolean ready) {
          work(); /* trailing
           * continued
           */
          // guard
          if (ready) {
            work();
          }
        }
      }
      """.trimIndent()
    val formatted = BlankLinesAroundBlockStatements.format(source)

    assertThat(formatted).isEqualTo(
      """
      class A {
        void run(boolean ready) {
          work(); /* trailing
           * continued
           */

          // guard
          if (ready) {
            work();
          }
        }
      }
      """.trimIndent(),
    )
    assertThat(BlankLinesAroundBlockStatements.format(formatted)).isEqualTo(formatted)
  }

  @Test
  fun separatesAStatementWithATrailingBlockCommentFromTheNextBlockStatement() {
    // JavaParser attaches the trailing comment to the if, see the review of #859
    val source = """
      class A {
        void run(boolean ready) {
          work(); /* trailing */
          if (ready) {
            work();
          }
          work(); /* trailing
           * continued
           */
          if (ready) {
            work();
          }
        }
      }
      """.trimIndent()
    val formatted = BlankLinesAroundBlockStatements.format(source)

    assertThat(formatted).isEqualTo(
      """
      class A {
        void run(boolean ready) {
          work(); /* trailing */

          if (ready) {
            work();
          }

          work(); /* trailing
           * continued
           */

          if (ready) {
            work();
          }
        }
      }
      """.trimIndent(),
    )
    assertThat(BlankLinesAroundBlockStatements.format(formatted)).isEqualTo(formatted)
  }

  @Test
  fun leavesStatementsWithoutABracedBodyAlone() {
    val source = """
      class A {
        int run(boolean ready) {
          int i = 0;
          if (ready) return 1;
          while (i < 3) i++;
          Runnable task = () -> {
            run(false);
          };
          return i;
        }
      }
      """.trimIndent()

    assertThat(BlankLinesAroundBlockStatements.format(source)).isEqualTo(source)
  }

  @Test
  fun isIdempotent() {
    val source = """
      class A {
        void run(boolean ready) {
          int i = 0;
          try {
            run(ready);
          }
          finally {
            i++;
          }
          switch (i) {
            case 1 -> {
              synchronized (this) {
                run(false);
              }
              i++;
            }
            default -> i--;
          }
        }
      }
      """.trimIndent()
    val formatted = BlankLinesAroundBlockStatements.format(source)

    assertThat(formatted).isNotEqualTo(source)
    assertThat(BlankLinesAroundBlockStatements.format(formatted)).isEqualTo(formatted)
  }

  @Test
  fun rejectsSourceItCannotParse() {
    assertThatThrownBy { BlankLinesAroundBlockStatements.format("class A { void run() { if ( } }") }
      .isInstanceOf(IllegalArgumentException::class.java)
      .hasMessageContaining("Can't parse")
  }

  @Test
  fun stepFormatsTheSource() {
    val source = "class A {\n  void run(boolean ready) {\n    run(ready);\n    if (ready) {\n      run(false);\n    }\n  }\n}\n"

    assertThat(BlankLinesAroundBlockStatements.create().format(source, File("A.java")))
      .isEqualTo(source.replace("    run(ready);\n", "    run(ready);\n\n"))
  }

  @Test
  fun stepCanBeSerializedForTheConfigurationCache() {
    assertThatCode { ObjectOutputStream(ByteArrayOutputStream()).use { it.writeObject(BlankLinesAroundBlockStatements.create()) } }
      .doesNotThrowAnyException()
  }
}

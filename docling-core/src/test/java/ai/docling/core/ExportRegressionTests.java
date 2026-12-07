package ai.docling.core;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

import org.junit.jupiter.api.Test;

import com.fasterxml.jackson.databind.ObjectMapper;

import ai.docling.core.DoclingDocument.BaseTextItem;
import ai.docling.core.DoclingDocument.DocItemLabel;
import ai.docling.core.DoclingDocument.GroupItem;
import ai.docling.core.DoclingDocument.GroupLabel;
import ai.docling.core.DoclingDocument.ListItem;
import ai.docling.core.DoclingDocument.RefItem;

/**
 * Regression tests for cases raised in review: very long numeric table cells (which overflowed the
 * regex stack), a large enumerated list (which was renumbered in quadratic time) and a cyclic child
 * reference (which overflowed the stack).
 */
class ExportRegressionTests {
  private static final ObjectMapper MAPPER = new ObjectMapper();

  /**
   * The cells of the body row are 100,000 nines (int path), {@code 1.} followed by 99,999 twos (float
   * path), a 99,999-digit number with an exponent, {@code 1__2.} followed by 100,000 threes (not a
   * number) and {@code 4_5}. The headers are {@code 1__2}, {@code 1_}, {@code 1_2}, {@code 3.5} and
   * {@code 1e3}. The golden files were written by Python docling-core 2.108.0.
   */
  @Test
  void veryLongNumericCellsMatchPython() throws IOException {
    DoclingDocument doc = MAPPER.readValue(resource("long_numeric_table.json"), DoclingDocument.class);
    assertThat(doc.toMarkdown()).isEqualTo(resource("long_numeric_table.md"));
    assertThat(doc.toText()).isEqualTo(resource("long_numeric_table.txt"));
  }

  @Test
  void largeEnumeratedListIsRenumberedInLinearTime() {
    int n = 20_000;
    DoclingDocument doc = enumeratedList(n);

    long start = System.nanoTime();
    String markdown = doc.toMarkdown();
    long markdownMillis = (System.nanoTime() - start) / 1_000_000;
    String text = doc.toText();

    StringBuilder expected = new StringBuilder();
    for (int i = 1; i <= n; i++) {
      expected.append(i).append(". item ").append(i).append('\n');
    }
    expected.setLength(expected.length() - 1);
    assertThat(markdown).isEqualTo(expected.toString());
    assertThat(text).isEqualTo(expected.toString());
    // the quadratic renumbering took ~12.9 s for 20,000 items
    assertThat(markdownMillis).isLessThan(5_000);
  }

  @Test
  void cyclicChildReferenceIsReported() {
    RefItem groupRef = RefItem.builder().ref("#/groups/0").build();
    GroupItem group = GroupItem.builder()
        .selfRef("#/groups/0")
        .parent(RefItem.builder().ref("#/body").build())
        .child(groupRef)
        .label(GroupLabel.SECTION)
        .build();
    DoclingDocument doc = DoclingDocument.builder()
        .name("cyclic")
        .body(GroupItem.builder().selfRef("#/body").child(groupRef).name("_root_").label(GroupLabel.UNSPECIFIED).build())
        .group(group)
        .build();

    assertThatThrownBy(doc::toMarkdown)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("#/groups/0");
    assertThatThrownBy(doc::toText)
        .isInstanceOf(IllegalArgumentException.class)
        .hasMessageContaining("#/groups/0");
  }

  /**
   * The list group refers to its second item through {@code #/texts/01}, which resolves to the same
   * item as {@code #/texts/1} but is not equal to that item's {@code self_ref}. Python compares the
   * resolved children, so the item is still numbered 2.
   */
  @Test
  void listItemPositionUsesResolvedChildrenRatherThanRefStrings() {
    DoclingDocument doc = enumeratedList(3, 1);
    assertThat(doc.toMarkdown()).isEqualTo("1. item 1\n2. item 2\n3. item 3");
  }

  private static DoclingDocument enumeratedList(int n) {
    return enumeratedList(n, -1);
  }

  private static DoclingDocument enumeratedList(int n, int oddRefIndex) {
    RefItem groupRef = RefItem.builder().ref("#/groups/0").build();
    GroupItem.Builder group = GroupItem.builder()
        .selfRef("#/groups/0")
        .parent(RefItem.builder().ref("#/body").build())
        .label(GroupLabel.LIST);
    List<BaseTextItem> texts = new ArrayList<>();
    for (int i = 0; i < n; i++) {
      String childRef = i == oddRefIndex ? "#/texts/0" + i : "#/texts/" + i;
      group.child(RefItem.builder().ref(childRef).build());
      texts.add(ListItem.builder()
          .selfRef("#/texts/" + i)
          .parent(groupRef)
          .label(DocItemLabel.LIST_ITEM)
          .orig("item " + (i + 1))
          .text("item " + (i + 1))
          .enumerated(true)
          .marker("")
          .build());
    }
    return DoclingDocument.builder()
        .name("list")
        .body(GroupItem.builder().selfRef("#/body").child(groupRef).name("_root_").label(GroupLabel.UNSPECIFIED).build())
        .group(group.build())
        .texts(texts)
        .build();
  }

  private static String resource(String name) {
    try (InputStream in = ExportRegressionTests.class.getResourceAsStream("/export/regression/" + name)) {
      if (in == null) {
        throw new IllegalArgumentException("Missing test resource: " + name);
      }
      return new String(in.readAllBytes(), StandardCharsets.UTF_8);
    }
    catch (IOException e) {
      throw new UncheckedIOException(e);
    }
  }
}

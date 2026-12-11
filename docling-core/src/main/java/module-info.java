open module ai.docling.core {
  requires static java.compiler;
  requires static org.jspecify;
  requires static lombok;
  requires static com.fasterxml.jackson.annotation;
  requires static com.fasterxml.jackson.databind;
  requires static tools.jackson.databind;

  exports ai.docling.core;
}

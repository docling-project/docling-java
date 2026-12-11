package ai.docling.serve.api;

import java.util.Collection;
import java.util.stream.Collectors;

import ai.docling.serve.api.spi.DoclingServeApiProvider;
import ai.docling.serve.api.spi.ServiceLoaderHelper;

final class DoclingServeApiProviders {
  private DoclingServeApiProviders() {
  }

  static DoclingServeApiProvider resolve() {
    return resolve(ServiceLoaderHelper.loadFactories(DoclingServeApiProvider.class));
  }

  static DoclingServeApiProvider resolve(Collection<DoclingServeApiProvider> providers) {
    return switch (providers.size()) {
      case 0 ->
          throw new IllegalStateException(
              "No instance of %s found to build a %s instance. You are probably missing a library on your classpath."
                  .formatted(DoclingServeApiProvider.class.getName(), DoclingServeApi.class.getName()));
      case 1 ->
          providers.iterator().next();
      default ->
          throw new IllegalStateException(
              "Multiple instances of %s found to build a %s instance: [%s]"
                  .formatted(DoclingServeApiProvider.class.getName(), DoclingServeApi.class.getName(), providers.stream()
                      .map(provider -> provider.getClass().getName())
                      .collect(Collectors.joining(", "))));
    };
  }
}

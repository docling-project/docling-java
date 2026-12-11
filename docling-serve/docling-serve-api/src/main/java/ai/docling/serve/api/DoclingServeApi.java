package ai.docling.serve.api;

/**
 * Docling Serve API interface.
 */
public interface DoclingServeApi extends DoclingServeHealthApi, DoclingServeConvertApi, DoclingServeChunkApi, DoclingServeClearApi, DoclingServeTaskApi {

  /**
   * Creates a new builder for a {@link DoclingServeApi}.
   *
   * <p>Calling {@link DoclingServeApiBuilder#build()} creates the API using the single
   * {@link ai.docling.serve.api.spi.DoclingServeApiProvider} available through {@link java.util.ServiceLoader}.
   *
   * @return a new builder with no option set
   */
  static DoclingServeApiBuilder builder() {
    return new DoclingServeApiBuilder();
  }

  /**
   * The configuration this API runs with.
   *
   * <p>Use {@code config().toBuilder()} to create a modified copy of this API through the available
   * {@link ai.docling.serve.api.spi.DoclingServeApiProvider}, for example
   * {@code api.config().toBuilder().logRequests().build()}.
   *
   * <p>Implementations must report the effective value of every option, so that an API built from the
   * returned configuration behaves like this one. An implementation created from a
   * {@link DoclingServeApiConfig} may simply return it.
   *
   * @return the configuration of this API
   */
  DoclingServeApiConfig config();
}

package zone.cogni.semanticz.indexer.utils;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch.core.BulkRequest;
import co.elastic.clients.elasticsearch.core.BulkResponse;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import zone.cogni.semanticz.indexer.utils.IndexingUtils;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;
import static org.mockito.ArgumentMatchers.*;

/** Public indexing methods must propagate transport failures; explicit collectors retain their contract. */
class IndexingRequestFailureTest {
  @Test
  void allRequestsStopOnTheFirstTransportFailure() throws Exception {
    var client = mock(ElasticsearchClient.class);
    when(client.bulk(any(BulkRequest.class))).thenThrow(new IOException("Injected network failure"));
    var document = new ObjectMapper().createObjectNode().put("title", "Test");
    var error = assertThrows(IllegalStateException.class, () -> IndexingUtils.simpleIndexAll(client, "local-test", List.of("urn:one", "urn:two"), id -> document));
    assertTrue(error.getMessage().contains("Elasticsearch indexing failed"));
    verify(client, times(1)).bulk(any(BulkRequest.class));
    assertInstanceOf(IOException.class, error.getCause().getCause());
  }

  @Test
  void anEarlierSuccessDoesNotHideTheNextFailureOrProcessRemainingDocuments() throws Exception {
    var client = mock(ElasticsearchClient.class);
    var success = BulkResponse.of(b -> b.errors(false).took(1).items(List.of()));
    when(client.bulk(any(BulkRequest.class))).thenReturn(success).thenThrow(new IOException("Injected network failure"));
    var documentsBuilt = new java.util.concurrent.atomic.AtomicInteger();
    assertThrows(IllegalStateException.class, () -> IndexingUtils.simpleIndexAll(client, "local-test", List.of("urn:one", "urn:two", "urn:three"), id -> {
      documentsBuilt.incrementAndGet();
      return new ObjectMapper().createObjectNode();
    }));
    assertEquals(2, documentsBuilt.get());
    verify(client, times(2)).bulk(any(BulkRequest.class));
  }

  @Test
  void singleDocumentRequestCannotSilentlyDisappearOnConnectionFailure() throws Exception {
    var client = mock(ElasticsearchClient.class);
    when(client.bulk(any(BulkRequest.class))).thenThrow(new IOException("Injected network failure"));
    assertThrows(IllegalStateException.class, () -> IndexingUtils.simpleIndexOne(client, "local-test", "urn:one", new ObjectMapper().createObjectNode()));
  }

  @Test
  void explicitExceptionCollectionOverloadKeepsItsExistingContract() throws Exception {
    var client = mock(ElasticsearchClient.class);
    when(client.bulk(any(BulkRequest.class))).thenThrow(new IOException("Injected network failure"));
    var errors = new ArrayList<Throwable>();
    assertTrue(IndexingUtils.simpleIndexOne(client, "local-test", "urn:one", new ObjectMapper().createObjectNode(), errors).isEmpty());
    assertEquals(1, errors.size());
  }

  @Test
  void successfulRequestsKeepWorking() throws Exception {
    var client = mock(ElasticsearchClient.class);
    when(client.bulk(any(BulkRequest.class))).thenReturn(BulkResponse.of(b -> b.errors(false).took(1).items(List.of())));
    assertDoesNotThrow(() -> IndexingUtils.simpleIndexAll(client, "local-test", List.of("urn:one", "urn:two"), id -> new ObjectMapper().createObjectNode()));
    verify(client, times(2)).bulk(any(BulkRequest.class));
  }
}

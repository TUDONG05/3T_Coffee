package threet.coffee.chatbot.knowledge;
import java.net.*;
import java.net.http.*;
import java.nio.charset.StandardCharsets;
import java.security.*;
import java.util.*;
import java.time.Instant;
import org.junit.jupiter.api.*;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.*;
import org.springframework.test.context.*;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.transaction.support.TransactionTemplate;
import org.springframework.web.server.ResponseStatusException;
import io.jsonwebtoken.Jwts;
import threet.coffee.chatbot.rag.*;
import static org.assertj.core.api.Assertions.*;
@SpringBootTest(webEnvironment=SpringBootTest.WebEnvironment.RANDOM_PORT) @ActiveProfiles("test") @Import(KnowledgeLifecycleTest.Fakes.class) class KnowledgeLifecycleTest {
    static final KeyPair KEYS=keys();
    @DynamicPropertySource static void properties(DynamicPropertyRegistry r) {
        r.add("spring.datasource.url", () -> "jdbc:h2:mem:knowledge-lifecycle;MODE=MySQL;DB_CLOSE_DELAY=-1");
        r.add("app.security.jwt.public-key",()->Base64.getEncoder().encodeToString(KEYS.getPublic().getEncoded()));
    }
    @LocalServerPort int port;
    @Autowired KnowledgeService service;
    @Autowired KnowledgeDocumentRepository documents;
    @Autowired KnowledgeContentRepository contents;
    @Autowired KnowledgeChunkRepository chunks;
    @Autowired TransactionTemplate tx;
    @Autowired Embeddings embeddings;
    @Autowired Vectors vectors;
    @BeforeEach void reset() {
        tx.executeWithoutResult(s-> {
            chunks.deleteAll();
            contents.deleteAll();
            documents.deleteAll();
        }
        );
        embeddings.fail=false;
        vectors.fail=false;
        vectors.matches=List.of();
        vectors.identity="test-index";
        vectors.deletedIndices.clear();
        vectors.points=List.of();
    }
    MockMultipartFile file(String name,String text) {
        return new MockMultipartFile("file",name,"text/plain",text.getBytes(StandardCharsets.UTF_8));
    }
    @Test void persistsIndexesEditsReindexesAndDeletesDocument() {
        var created=service.upload(file("../../coffee.md","Cà phê rang vừa có vị cân bằng."),"Cà phê", "Hướng dẫn");
        assertThat(created.filename()).isEqualTo("coffee.md");
        assertThat(created.status()).isEqualTo("QUEUED");
        assertThat(service.download(created.id()).bytes()).isEqualTo("Cà phê rang vừa có vị cân bằng.".getBytes(StandardCharsets.UTF_8));
        assertThat(service.list("Cà",0,10).getTotalElements()).isEqualTo(1);
        assertThat(service.list("%",0,10).getTotalElements()).isZero();
        service.processNext();
        assertThat(service.detail(created.id()).status()).isEqualTo("READY");
        assertThat(vectors.points).hasSize(1);
        service.update(created.id(),new KnowledgeDtos.Metadata("Cà phê mới",""));
        assertThat(service.detail(created.id()).status()).isEqualTo("QUEUED");
        service.processNext();
        assertThat(vectors.points.getFirst().title()).isEqualTo("Cà phê mới");
        service.delete(created.id());
        assertThat(documents.existsById(created.id())).isFalse();
        assertThat(contents.count()).isZero();
        assertThat(chunks.count()).isZero();
    }
    @Test void failedIndexAndDeleteRemainRetryableAndNeverReady() {
        var d=service.upload(file("coffee.txt","Nội dung tài liệu"),"Hướng dẫn","");
        embeddings.fail=true;
        service.processNext();
        assertThat(service.detail(d.id()).status()).isEqualTo("FAILED");
        assertThat(service.detail(d.id()).errorMessage()).doesNotContain("secret");
        embeddings.fail=false;
        service.reindex(d.id());
        service.processNext();
        assertThat(service.detail(d.id()).status()).isEqualTo("READY");
        vectors.fail=true;
        assertThatThrownBy(()->service.delete(d.id())).isInstanceOf(ResponseStatusException.class);
        assertThat(service.detail(d.id()).status()).isEqualTo("FAILED");
        assertThat(contents.existsById(d.id())).isTrue();
        assertThatThrownBy(() -> service.reindex(d.id())).isInstanceOf(ResponseStatusException.class);
        vectors.fail=false;
        service.delete(d.id());
        assertThat(documents.existsById(d.id())).isFalse();
    }
    @Test void recoversInterruptedJobsAndRejectsConcurrentChanges() {
        var d=service.upload(file("coffee.txt","Nội dung tài liệu"),"Hướng dẫn","");
        tx.executeWithoutResult(s-> {
            var entity=documents.findById(d.id()).orElseThrow();
            entity.status="PROCESSING";
            documents.save(entity);
        }
        );
        assertThatThrownBy(()->service.reindex(d.id())).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->service.update(d.id(),new KnowledgeDtos.Metadata("Khác",""))).isInstanceOf(ResponseStatusException.class);
        assertThatThrownBy(()->service.delete(d.id())).isInstanceOf(ResponseStatusException.class);
        service.recover();
        assertThat(service.detail(d.id()).status()).isEqualTo("QUEUED");
    }
    @Test
    void partialIndexFailureKeepsCleanupLocationAcrossConfigurationChanges() {
        var d = service.upload(file("coffee.txt", "Nội dung tài liệu"), "Tài liệu", "");
        vectors.fail = true;
        service.processNext();
        assertThat(service.detail(d.id()).status()).isEqualTo("FAILED");
        assertThat(documents.findById(d.id()).orElseThrow().indexedCollection).isEqualTo("test-index");
        vectors.fail = false;
        vectors.identity = "changed-index";
        service.delete(d.id());
        assertThat(vectors.deletedIndices).containsExactly("test-index");
    }
    @Test
    void recoveryLeavesAnotherLiveWorkerUntouched() {
        var created = service.upload(file("coffee.txt", "Nội dung tài liệu"), "Tài liệu", "");
        tx.executeWithoutResult(s -> {
            var d = documents.findById(created.id()).orElseThrow();
            d.status = "PROCESSING";
            d.workerOwner = "other-worker";
            d.leaseUntil = java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).plusMinutes(5);
            documents.save(d);
        });
        service.recover();
        assertThat(service.detail(created.id()).status()).isEqualTo("PROCESSING");
        tx.executeWithoutResult(s -> {
            var d = documents.findById(created.id()).orElseThrow();
            d.leaseUntil = java.time.LocalDateTime.now(java.time.ZoneOffset.UTC).minusMinutes(1);
            documents.save(d);
        });
        service.recover();
        assertThat(service.detail(created.id()).status()).isEqualTo("QUEUED");
    }
    @Test void retrievalFiltersUnreadyDocumentsAndUsesAuthoritativeMetadata() {
        var d=service.upload(file("coffee.txt","Nội dung tài liệu"),"Tiêu đề thật","");
        vectors.matches=List.of(new RagVectorGateway.Match(d.id(),"Stale","stale.txt",0,"Nội dung tài liệu",0.9));
        assertThat(service.search("cà phê")).isEmpty();
        service.processNext();
        assertThat(service.search("cà phê").getFirst().title()).isEqualTo("Tiêu đề thật");
    }
    @Test void apiRequiresAdminAndRejectsInvalidQueries() throws Exception {
        assertThat(get("/api/knowledge/documents",null).statusCode()).isEqualTo(401);
        assertThat(get("/api/knowledge/documents",token("CUSTOMER")).statusCode()).isEqualTo(403);
        assertThat(get("/api/knowledge/documents",token("ADMIN")).statusCode()).isEqualTo(200);
        assertThat(get("/api/knowledge/documents?size=1000",token("ADMIN")).statusCode()).isEqualTo(400);
        assertThat(get("/api/knowledge/config",token("ADMIN")).body()).contains("embeddingConfigured").doesNotContain("secret");
    }
    @Test
    void multipartUploadAndAuthenticatedDownloadWorkOverHttp() throws Exception {
        String boundary = "knowledge-test-boundary";
        String payload = "--" + boundary + "\r\nContent-Disposition: form-data; name=\"title\"\r\n\r\nTài liệu cà phê\r\n"
            + "--" + boundary + "\r\nContent-Disposition: form-data; name=\"file\"; filename=\"coffee.txt\"\r\nContent-Type: text/plain\r\n\r\nCà phê Việt Nam\r\n"
            + "--" + boundary + "--\r\n";
        var upload = HttpRequest.newBuilder(URI.create("http://localhost:" + port + "/api/knowledge/documents"))
            .header("Authorization", "Bearer " + token("ADMIN"))
            .header("Content-Type", "multipart/form-data; boundary=" + boundary)
            .POST(HttpRequest.BodyPublishers.ofString(payload)).build();
        var response = HttpClient.newHttpClient().send(upload, HttpResponse.BodyHandlers.ofString());
        assertThat(response.statusCode()).isEqualTo(202);
        var body = new com.fasterxml.jackson.databind.ObjectMapper().readTree(response.body());
        long id = body.path("id").asLong();
        assertThat(body.path("title").asText()).isEqualTo("Tài liệu cà phê");
        assertThat(get("/api/knowledge/documents/" + id + "/download", token("ADMIN")).body()).isEqualTo("Cà phê Việt Nam");
        assertThat(get("/api/knowledge/documents/" + id + "/download", token("CUSTOMER")).statusCode()).isEqualTo(403);
    }
    HttpResponse<String> get(String path,String token)throws Exception {
        var builder=HttpRequest.newBuilder(URI.create("http://localhost:"+port+path)).GET();
        if(token!=null)builder.header("Authorization","Bearer "+token);
        return HttpClient.newHttpClient().send(builder.build(),HttpResponse.BodyHandlers.ofString());
    }
    static KeyPair keys() {
        try {
            var generator=KeyPairGenerator.getInstance("RSA");
            generator.initialize(2048);
            return generator.generateKeyPair();
        }
        catch(Exception ex) {
            throw new RuntimeException(ex);
        }
    }
    String token(String role) {
        return Jwts.builder().subject("1").claim("roles",List.of(role)).expiration(Date.from(Instant.now().plusSeconds(300))).signWith(KEYS.getPrivate()).compact();
    }
    @TestConfiguration static class Fakes {
        @Bean @Primary Embeddings testEmbeddings() {
            return new Embeddings();
        }
        @Bean @Primary Vectors testVectors() {
            return new Vectors();
        }
    }
    static class Embeddings implements RagEmbeddingGateway {
        boolean fail;
        public List<List<Double>> embedDocuments(List<String> texts,String title) {
            if(fail)throw new IllegalStateException("secret");
            return texts.stream().map(t->List.of(1.0,0.0)).toList();
        }
        public List<Double> embedQuery(String text) {
            return List.of(1.0,0.0);
        }
        public String model() {
            return "test-model";
        }
        public int dimensions() {
            return 2;
        }
        public boolean configured() {
            return true;
        }
    }
    static class Vectors implements RagVectorGateway {
        boolean fail;
        String identity="test-index";
        List<String> deletedIndices=new ArrayList<>();
        List<Chunk> points=List.of();
        List<Match> matches=List.of();
        public String indexIdentity() { return identity; }
        public void deleteFromIndex(long id, String index) { delete(id); deletedIndices.add(index); }
        public void replace(long id,List<Chunk> points) {
            if(fail)throw new IllegalStateException("secret");
            this.points=points;
        }
        public void delete(long id) {
            if(fail)throw new IllegalStateException("secret");
            points=List.of();
        }
        public List<Match> search(List<Double> vector, int limit, List<Long> ids) {
            return matches.stream().filter(m -> ids.contains(m.documentId())).limit(limit).toList();
        }
        public List<Match> search(List<Double> vector,int limit) {
            return matches;
        }
        public boolean configured() {
            return true;
        }
    }
}

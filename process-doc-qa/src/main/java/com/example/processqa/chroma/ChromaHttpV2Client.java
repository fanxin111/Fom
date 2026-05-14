package com.example.processqa.chroma;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.core.env.Environment;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpStatusCodeException;
import org.springframework.web.client.RestTemplate;
import org.springframework.web.util.UriComponentsBuilder;

import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 调用 Chroma 1.x 的 <code>/api/v2</code> REST（与仅支持 /api/v1 的旧 Java 客户端不同）。
 */
@Component
public class ChromaHttpV2Client {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String baseUrl;
    private final String tenant;
    private final String database;

    public ChromaHttpV2Client(RestTemplate restTemplate, ObjectMapper objectMapper, Environment env) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        String b = env.getProperty("chroma.base-url", "http://localhost:9090");
        while (b.endsWith("/")) {
            b = b.substring(0, b.length() - 1);
        }
        this.baseUrl = b;
        this.tenant = env.getProperty("chroma.tenant", "default_tenant");
        this.database = env.getProperty("chroma.database", "default_database");
    }

    private URI collectionsBaseUri() {
        return UriComponentsBuilder.fromHttpUrl(baseUrl)
                .path("/api/v2/tenants/{tenant}/databases/{database}/collections")
                .buildAndExpand(tenant, database)
                .encode()
                .toUri();
    }

    public void heartbeat() {
        URI uri = UriComponentsBuilder.fromHttpUrl(baseUrl).path("/api/v2/heartbeat").build().toUri();
        try {
            ResponseEntity<String> res = restTemplate.exchange(
                    uri, HttpMethod.GET, new HttpEntity<Void>(acceptHeaders()), String.class);
            if (!res.getStatusCode().is2xxSuccessful()) {
                throw new ChromaAccessException(res.getStatusCodeValue(), "heartbeat 非成功: " + res.getBody());
            }
        } catch (HttpStatusCodeException e) {
            throw toChromaException(e);
        }
    }

    public void deleteCollectionIfExists(String collectionName) {
        URI uri = UriComponentsBuilder.fromUri(collectionsBaseUri())
                .pathSegment(collectionName)
                .build()
                .encode()
                .toUri();
        try {
            restTemplate.exchange(uri, HttpMethod.DELETE, new HttpEntity<Void>(acceptHeaders()), Void.class);
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode().value() == 404) {
                return;
            }
            throw toChromaException(e);
        }
    }

    public String getOrCreateCollectionId(String collectionName, Map<String, Object> metadata) {
        URI getUri = UriComponentsBuilder.fromUri(collectionsBaseUri())
                .pathSegment(collectionName)
                .build()
                .encode()
                .toUri();
        try {
            ResponseEntity<String> res = restTemplate.exchange(
                    getUri, HttpMethod.GET, new HttpEntity<Void>(acceptHeaders()), String.class);
            JsonNode root = objectMapper.readTree(res.getBody());
            if (!root.has("id")) {
                throw new ChromaAccessException(res.getStatusCodeValue(), "获取 collection 响应缺少 id: " + res.getBody());
            }
            return root.get("id").asText();
        } catch (HttpStatusCodeException e) {
            if (e.getStatusCode().value() != 404) {
                throw toChromaException(e);
            }
        } catch (ChromaAccessException e) {
            throw e;
        } catch (Exception e) {
            throw new ChromaAccessException(0, "读取 collection 失败: " + e.getMessage(), e);
        }

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("name", collectionName);
        body.put("metadata", metadata != null ? metadata : Collections.<String, Object>emptyMap());
        body.put("get_or_create", Boolean.TRUE);

        URI postUri = collectionsBaseUri();
        try {
            String json = objectMapper.writeValueAsString(body);
            HttpEntity<String> entity = new HttpEntity<String>(json, postJsonHeaders());
            ResponseEntity<String> created = restTemplate.exchange(postUri, HttpMethod.POST, entity, String.class);
            if (!created.getStatusCode().is2xxSuccessful() || created.getBody() == null) {
                throw new ChromaAccessException(created.getStatusCodeValue(), "创建 collection 失败: " + created.getBody());
            }
            JsonNode root = objectMapper.readTree(created.getBody());
            if (!root.has("id")) {
                throw new ChromaAccessException(created.getStatusCodeValue(), "创建 collection 响应缺少 id: " + created.getBody());
            }
            return root.get("id").asText();
        } catch (HttpStatusCodeException e) {
            throw toChromaException(e);
        } catch (ChromaAccessException e) {
            throw e;
        } catch (Exception e) {
            throw new ChromaAccessException(0, "创建 collection 失败: " + e.getMessage(), e);
        }
    }

    public void addRecords(String collectionId, List<float[]> embeddings, List<String> documents,
                          List<Map<String, String>> metadatas, List<String> ids) {
        URI uri = UriComponentsBuilder.fromUri(collectionsBaseUri())
                .pathSegment(collectionId, "add")
                .build()
                .encode()
                .toUri();

        List<List<Double>> embJson = new ArrayList<List<Double>>();
        for (float[] row : embeddings) {
            List<Double> line = new ArrayList<Double>(row.length);
            for (float v : row) {
                line.add((double) v);
            }
            embJson.add(line);
        }

        List<Map<String, Object>> metaObj = new ArrayList<Map<String, Object>>();
        if (metadatas != null) {
            for (Map<String, String> m : metadatas) {
                Map<String, Object> one = new LinkedHashMap<String, Object>();
                if (m != null) {
                    for (Map.Entry<String, String> e : m.entrySet()) {
                        one.put(e.getKey(), e.getValue());
                    }
                }
                metaObj.add(one);
            }
        }

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("ids", ids);
        body.put("embeddings", embJson);
        body.put("documents", documents);
        body.put("metadatas", metaObj);

        postJson(uri, body);
    }

    public JsonNode query(String collectionId, float[] queryEmbedding, int nResults, List<String> include) {
        URI uri = UriComponentsBuilder.fromUri(collectionsBaseUri())
                .pathSegment(collectionId, "query")
                .build()
                .encode()
                .toUri();

        List<Double> vec = new ArrayList<Double>(queryEmbedding.length);
        for (float v : queryEmbedding) {
            vec.add((double) v);
        }

        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("query_embeddings", Collections.singletonList(vec));
        body.put("n_results", nResults);
        body.put("include", include);

        try {
            String json = objectMapper.writeValueAsString(body);
            HttpEntity<String> entity = new HttpEntity<String>(json, postJsonHeaders());
            ResponseEntity<String> res = restTemplate.exchange(uri, HttpMethod.POST, entity, String.class);
            if (!res.getStatusCode().is2xxSuccessful() || res.getBody() == null) {
                throw new ChromaAccessException(res.getStatusCodeValue(), "query 失败: " + res.getBody());
            }
            return objectMapper.readTree(res.getBody());
        } catch (HttpStatusCodeException e) {
            throw toChromaException(e);
        } catch (ChromaAccessException e) {
            throw e;
        } catch (Exception e) {
            throw new ChromaAccessException(0, "query 请求失败: " + e.getMessage(), e);
        }
    }

    private void postJson(URI uri, Object body) {
        try {
            String json = objectMapper.writeValueAsString(body);
            HttpEntity<String> entity = new HttpEntity<String>(json, postJsonHeaders());
            ResponseEntity<String> res = restTemplate.exchange(uri, HttpMethod.POST, entity, String.class);
            if (!res.getStatusCode().is2xxSuccessful()) {
                throw new ChromaAccessException(res.getStatusCodeValue(), "Chroma 请求失败: " + res.getBody());
            }
        } catch (HttpStatusCodeException e) {
            throw toChromaException(e);
        } catch (ChromaAccessException e) {
            throw e;
        } catch (Exception e) {
            throw new ChromaAccessException(0, "Chroma 请求失败: " + e.getMessage(), e);
        }
    }

    private static HttpHeaders acceptHeaders() {
        HttpHeaders h = new HttpHeaders();
        h.setAccept(Collections.singletonList(MediaType.APPLICATION_JSON));
        h.setAcceptCharset(Collections.singletonList(StandardCharsets.UTF_8));
        return h;
    }

    private static HttpHeaders postJsonHeaders() {
        HttpHeaders h = acceptHeaders();
        h.setContentType(MediaType.APPLICATION_JSON);
        return h;
    }

    private static ChromaAccessException toChromaException(HttpStatusCodeException e) {
        String msg = e.getStatusCode().toString() + ": " + safeTrim(e.getResponseBodyAsString());
        return new ChromaAccessException(e.getStatusCode().value(), msg, e);
    }

    private static String safeTrim(String s) {
        if (s == null) {
            return "";
        }
        String t = s.trim();
        return t.length() > 800 ? t.substring(0, 800) + "..." : t;
    }
}

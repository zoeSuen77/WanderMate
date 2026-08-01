package com.wandermate.api.service;

import com.wandermate.api.config.AgentInternalProperties;
import com.wandermate.api.domain.KnowledgeDocumentEntity;
import com.wandermate.api.dto.KnowledgeDtos.*;
import com.wandermate.api.repository.KnowledgeDocumentRepository;
import com.wandermate.api.support.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.text.Normalizer;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class KnowledgeService {
    private static final int MAX_DOCUMENTS_PER_TRIP = 50;
    private static final int MAX_CHUNK_CHARACTERS = 800;
    private static final Pattern LATIN_TERM = Pattern.compile("[a-z0-9]{2,}");

    private final KnowledgeDocumentRepository documents;
    private final TripService trips;
    private final AgentInternalProperties properties;

    public KnowledgeService(KnowledgeDocumentRepository documents, TripService trips,
            AgentInternalProperties properties) {
        this.documents = documents;
        this.trips = trips;
        this.properties = properties;
    }

    @Transactional
    public KnowledgeDocumentResponse importDocument(UUID tripId, ImportKnowledgeDocumentRequest request) {
        requireEnabled();
        trips.get(tripId);
        if (documents.countByUserIdAndTripId(TripService.LOCAL_USER_ID, tripId) >= MAX_DOCUMENTS_PER_TRIP) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "KNOWLEDGE_DOCUMENT_LIMIT",
                "每个旅行最多导入 50 份资料");
        }
        String fileName = sanitizeFileName(request.fileName());
        String content = request.content().strip();
        if (content.isEmpty()) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "KNOWLEDGE_DOCUMENT_EMPTY", "资料内容不能为空");
        }
        String title = request.title() == null || request.title().isBlank() ? fileName : request.title().trim();
        KnowledgeDocumentEntity saved = documents.save(new KnowledgeDocumentEntity(
            TripService.LOCAL_USER_ID, tripId, fileName, title, request.mediaType(), content));
        return response(saved);
    }

    @Transactional(readOnly = true)
    public List<KnowledgeDocumentResponse> list(UUID tripId) {
        requireEnabled();
        trips.get(tripId);
        return documents.findByUserIdAndTripIdOrderByCreatedAtDesc(TripService.LOCAL_USER_ID, tripId)
            .stream().map(this::response).toList();
    }

    @Transactional
    public void delete(UUID tripId, UUID documentId) {
        requireEnabled();
        trips.get(tripId);
        KnowledgeDocumentEntity document = documents.findByIdAndUserIdAndTripId(
            documentId, TripService.LOCAL_USER_ID, tripId).orElseThrow(() ->
                new ApiException(HttpStatus.NOT_FOUND, "KNOWLEDGE_DOCUMENT_NOT_FOUND", "旅行资料不存在"));
        documents.delete(document);
    }

    @Transactional(readOnly = true)
    public KnowledgeSearchResponse search(KnowledgeSearchRequest request) {
        requireEnabled();
        trips.get(request.tripId());
        String query = normalize(request.query());
        Set<String> queryTerms = terms(query);
        if (queryTerms.isEmpty()) {
            return new KnowledgeSearchResponse(request.tripId(), request.query(), List.of(), "RAG");
        }
        List<ScoredSnippet> matches = new ArrayList<>();
        for (KnowledgeDocumentEntity document : documents.findByUserIdAndTripIdOrderByCreatedAtDesc(
                TripService.LOCAL_USER_ID, request.tripId())) {
            List<String> chunks = chunks(document.content);
            for (int index = 0; index < chunks.size(); index++) {
                String text = chunks.get(index);
                Set<String> chunkTerms = terms(text);
                long overlap = queryTerms.stream().filter(chunkTerms::contains).count();
                double score = (double) overlap / queryTerms.size();
                if (normalize(text).contains(query)) score += 1.0;
                if (score > 0) {
                    matches.add(new ScoredSnippet(score, new KnowledgeSnippetResponse(
                        document.id, document.fileName, document.id + ":" + (index + 1),
                        "第 " + (index + 1) + " 段", text, roundScore(score), "RAG")));
                }
            }
        }
        List<KnowledgeSnippetResponse> snippets = matches.stream()
            .sorted(Comparator.comparingDouble(ScoredSnippet::score).reversed()
                .thenComparing(value -> value.snippet().fileName())
                .thenComparing(value -> value.snippet().chunkId()))
            .limit(request.limit()).map(ScoredSnippet::snippet).toList();
        return new KnowledgeSearchResponse(request.tripId(), request.query(), snippets, "RAG");
    }

    private List<String> chunks(String content) {
        List<String> values = new ArrayList<>();
        for (String paragraph : content.replace("\r\n", "\n").split("\n\\s*\n")) {
            String value = paragraph.strip();
            int[] codePoints = value.codePoints().toArray();
            for (int start = 0; start < codePoints.length; start += MAX_CHUNK_CHARACTERS) {
                values.add(new String(codePoints, start, Math.min(MAX_CHUNK_CHARACTERS, codePoints.length - start)));
            }
        }
        return values;
    }

    private Set<String> terms(String value) {
        String normalized = normalize(value);
        Set<String> values = new HashSet<>();
        Matcher matcher = LATIN_TERM.matcher(normalized);
        while (matcher.find()) values.add(matcher.group());
        StringBuilder han = new StringBuilder();
        normalized.codePoints().forEach(codePoint -> {
            if (Character.UnicodeScript.of(codePoint) == Character.UnicodeScript.HAN) han.appendCodePoint(codePoint);
            else han.append(' ');
        });
        for (String sequence : han.toString().split(" +")) {
            int[] points = sequence.codePoints().toArray();
            if (points.length == 1) values.add(sequence);
            for (int index = 0; index + 1 < points.length; index++) {
                values.add(new String(points, index, 2));
            }
        }
        return values;
    }

    private String normalize(String value) {
        return Normalizer.normalize(value, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT)
            .replaceAll("\\s+", " ").trim();
    }

    private String sanitizeFileName(String value) {
        String fileName = value.replace('\\', '/');
        fileName = fileName.substring(fileName.lastIndexOf('/') + 1).trim();
        if (fileName.isEmpty() || fileName.equals(".") || fileName.equals("..")) {
            throw new ApiException(HttpStatus.UNPROCESSABLE_ENTITY, "INVALID_KNOWLEDGE_FILE_NAME", "资料文件名无效");
        }
        return fileName;
    }

    private KnowledgeDocumentResponse response(KnowledgeDocumentEntity value) {
        return new KnowledgeDocumentResponse(value.id, value.tripId, value.fileName, value.title,
            value.mediaType, value.content.length(), value.createdAt);
    }

    private double roundScore(double value) {
        return Math.round(value * 10_000.0) / 10_000.0;
    }

    private void requireEnabled() {
        if (!properties.isRagEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "RAG_DISABLED", "用户资料检索功能未开启");
        }
    }

    private record ScoredSnippet(double score, KnowledgeSnippetResponse snippet) {}
}

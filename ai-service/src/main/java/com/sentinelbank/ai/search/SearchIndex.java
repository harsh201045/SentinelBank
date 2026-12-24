package com.sentinelbank.ai.search;

import java.io.IOException;
import java.io.StringReader;

import org.springframework.stereotype.Component;

import com.sentinelbank.ai.AiExceptions.DependencyUnavailableException;
import com.sentinelbank.common.messaging.InvalidEventException;

import co.elastic.clients.elasticsearch.ElasticsearchClient;
import co.elastic.clients.elasticsearch._types.ElasticsearchException;

/** Creates the Elasticsearch indexes and hides its exceptions. */
@Component
public class SearchIndex {

    public static final String EVENTS = "activity-events";
    public static final String INCIDENTS = "ai-incidents";

    // "dynamic: false": fields we don't list are stored but not searchable. Otherwise every new
    // detail an event brings would become an index field, with a type guessed from its first value.
    private static final String EVENTS_MAPPING = """
            {"mappings": {"dynamic": false, "properties": {
              "timestamp":    {"type": "date"},
              "minuteOfDay":  {"type": "short"},
              "actor":        {"type": "keyword", "ignore_above": 1000},
              "action":       {"type": "keyword", "ignore_above": 1000},
              "resourceId":   {"type": "keyword", "ignore_above": 1000},
              "branch":       {"type": "keyword", "ignore_above": 1000},
              "outcome":      {"type": "keyword", "ignore_above": 1000},
              "vip":          {"type": "boolean"}
            }}}""";
    private static final String INCIDENTS_MAPPING = "{\"mappings\": {\"dynamic\": false}}";

    @FunctionalInterface
    public interface Request<T> {
        T run(ElasticsearchClient client) throws IOException;
    }

    private final ElasticsearchClient client;
    private volatile boolean ready;

    public SearchIndex(ElasticsearchClient client) {
        this.client = client;
    }

    public <T> T call(Request<T> request) {
        try {
            createIndexes();
            return request.run(client);
        } catch (ElasticsearchException e) {
            if (e.status() == 400) {
                // Elasticsearch will never accept this document. Not its message: it can contain the data
                throw new InvalidEventException("Refused by Elasticsearch: " + e.error().type());
            }
            throw new DependencyUnavailableException("Elasticsearch", e);
        } catch (IOException e) {
            throw new DependencyUnavailableException("Elasticsearch", e);
        }
    }

    /** On first use, not at startup: the service can start before Elasticsearch. */
    private void createIndexes() throws IOException {
        if (!ready) {
            synchronized (this) {
                if (!ready) {
                    create(EVENTS, EVENTS_MAPPING);
                    create(INCIDENTS, INCIDENTS_MAPPING);
                    ready = true;
                }
            }
        }
    }

    private void create(String index, String mapping) throws IOException {
        if (client.indices().exists(e -> e.index(index)).value()) {
            return;
        }
        try {
            client.indices().create(c -> c.index(index).withJson(new StringReader(mapping)));
        } catch (ElasticsearchException e) {
            if (!"resource_already_exists_exception".equals(e.error().type())) { // another instance was faster
                throw e;
            }
        }
    }
}

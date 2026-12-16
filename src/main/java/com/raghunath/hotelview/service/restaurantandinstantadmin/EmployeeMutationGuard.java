package com.raghunath.hotelview.service.restaurantandinstantadmin;

import com.mongodb.MongoException;

import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import org.springframework.stereotype.Service;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.Objects;
import java.util.function.Supplier;

@Service
public class EmployeeMutationGuard {

    private static final String COLLECTION =
            "employee_mutation_guards";

    private static final int MAX_ATTEMPTS = 3;

    private final MongoTemplate mongoTemplate;

    private final TransactionTemplate transactionTemplate;

    public EmployeeMutationGuard(
            MongoTemplate mongoTemplate,
            MongoDatabaseFactory databaseFactory
    ) {

        this.mongoTemplate = mongoTemplate;

        MongoTransactionManager transactionManager =
                new MongoTransactionManager(databaseFactory);

        this.transactionTemplate =
                new TransactionTemplate(transactionManager);

        this.transactionTemplate.setPropagationBehavior(
                TransactionDefinition.PROPAGATION_REQUIRES_NEW
        );

        this.transactionTemplate.setTimeout(15);
    }

    // ==========================================
    // EXECUTE EMPLOYEE MUTATION SAFELY
    // ==========================================

    public <T> T execute(
            String hotelId,
            Supplier<T> operation
    ) {

        if (hotelId == null || hotelId.isBlank()) {

            throw new IllegalArgumentException(
                    "Hotel ID is required"
            );
        }

        Objects.requireNonNull(operation);

        initializeGuard(hotelId);

        for (int attempt = 1;
             attempt <= MAX_ATTEMPTS;
             attempt++) {

            try {

                return transactionTemplate.execute(status -> {

                    Query query = Query.query(
                            Criteria.where("_id").is(hotelId)
                    );

                    Update update = new Update()
                            .inc("version", 1L);

                    var result = mongoTemplate.updateFirst(
                            query,
                            update,
                            COLLECTION
                    );

                    if (result.getMatchedCount() != 1) {

                        throw new IllegalStateException(
                                "Employee mutation guard not found"
                        );
                    }

                    return operation.get();
                });

            } catch (RuntimeException exception) {

                if (attempt == MAX_ATTEMPTS
                        || !isRetryable(exception)) {

                    throw exception;
                }
            }
        }

        throw new IllegalStateException(
                "Unable to complete employee operation"
        );
    }

    // ==========================================
    // INITIALIZE HOTEL GUARD
    // ==========================================

    private void initializeGuard(String hotelId) {

        Query query = Query.query(
                Criteria.where("_id").is(hotelId)
        );

        Update update = new Update()

                .setOnInsert("hotelId", hotelId)

                .setOnInsert("version", 0L);

        try {

            mongoTemplate.upsert(
                    query,
                    update,
                    COLLECTION
            );

        } catch (
                org.springframework.dao.DuplicateKeyException exception
        ) {

            if (!mongoTemplate.exists(query, COLLECTION)) {

                throw exception;
            }
        }
    }

    // ==========================================
    // RETRY TRANSIENT TRANSACTION ERRORS
    // ==========================================

    private boolean isRetryable(Throwable exception) {

        boolean transientError = false;

        Throwable current = exception;

        while (current != null) {

            if (current instanceof MongoException mongoException) {

                if (mongoException.hasErrorLabel(
                        "UnknownTransactionCommitResult"
                )) {

                    return false;
                }

                if (mongoException.hasErrorLabel(
                        "TransientTransactionError"
                )) {

                    transientError = true;
                }
            }

            current = current.getCause();
        }

        return transientError;
    }
}
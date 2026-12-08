package com.aquasuite.ims.integration.crm;

import com.aquasuite.ims.dto.crm.response.CreditEvidenceDocument;
import com.aquasuite.ims.exception.AppException;
import com.aquasuite.ims.exception.crm.CrmErrorCode;
import com.aquasuite.ims.integration.storage.PrivateObjectStorageService;
import com.aquasuite.ims.integration.storage.StorageException;
import com.aquasuite.ims.integration.storage.StorageUploadPolicy;
import io.minio.MinioClient;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.util.Set;
import java.util.UUID;

@Service
public class CreditEvidenceStorageService {

    private static final long MAX_FILE_SIZE = 5L * 1024 * 1024;
    private static final Set<String> ALLOWED_CONTENT_TYPES = Set.of(
            "image/jpeg", "image/jpg", "image/png", "image/webp"
    );

    private final PrivateObjectStorageService objectStorageService;

    CreditEvidenceStorageService() {
        this.objectStorageService = new PrivateObjectStorageService();
    }

    @Autowired
    public CreditEvidenceStorageService(PrivateObjectStorageService objectStorageService) {
        this.objectStorageService = objectStorageService;
    }

    static CreditEvidenceStorageService forTesting(MinioClient minioClient, String bucket) {
        return new CreditEvidenceStorageService(PrivateObjectStorageService.forTesting(minioClient, bucket));
    }

    public String upload(UUID customerId, MultipartFile file) {
        StorageUploadPolicy policy = new StorageUploadPolicy(
                "credit-profile-evidence/" + customerId,
                MAX_FILE_SIZE,
                ALLOWED_CONTENT_TYPES,
                false
        );
        try {
            return objectStorageService.upload(policy, file).objectKey();
        } catch (StorageException ex) {
            throw switch (ex.getReason()) {
                case INVALID_FILE -> new AppException(CrmErrorCode.INVALID_CREDIT_EVIDENCE);
                case TOO_LARGE -> new AppException(CrmErrorCode.CREDIT_EVIDENCE_TOO_LARGE);
                case STORAGE_UNAVAILABLE -> new AppException(CrmErrorCode.CREDIT_EVIDENCE_STORAGE_UNAVAILABLE);
                case IO_ERROR, NOT_FOUND -> new AppException(CrmErrorCode.CREDIT_EVIDENCE_UPLOAD_FAILED);
            };
        }
    }

    public void requireOwnedObject(UUID customerId, String objectKey) {
        try {
            objectStorageService.requireOwnedObject("credit-profile-evidence/" + customerId, objectKey);
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.STORAGE_UNAVAILABLE) {
                throw new AppException(CrmErrorCode.CREDIT_EVIDENCE_STORAGE_UNAVAILABLE);
            }
            throw new AppException(CrmErrorCode.INVALID_CREDIT_EVIDENCE);
        }
    }

    public CreditEvidenceDocument read(String objectKey) {
        try {
            StorageUploadPolicy.StoredObject stored = objectStorageService.read(objectKey);
            return new CreditEvidenceDocument(stored.content(), stored.contentType(), stored.fileName());
        } catch (StorageException ex) {
            if (ex.getReason() == StorageException.FailureReason.STORAGE_UNAVAILABLE) {
                throw new AppException(CrmErrorCode.CREDIT_EVIDENCE_STORAGE_UNAVAILABLE);
            }
            throw new AppException(CrmErrorCode.CREDIT_EVIDENCE_NOT_FOUND);
        }
    }
}

package bd.sentinelx.service;

import java.util.Map;

public interface NidVerificationService {

    Map<String, Object> verifyNid(String nidNumber, String dateOfBirth);
}

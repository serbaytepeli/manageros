package com.manageros.core.ai;

import com.manageros.core.common.crypto.Hashing;
import com.manageros.core.team.TeamService;
import java.util.UUID;
import org.springframework.stereotype.Service;

/** Shared text refinement used by every report module. Names are pseudonymised before leaving the core. */
@Service
public class CommunicationCoach {

    private final AiGateway gateway;
    private final AiServiceClient client;
    private final TeamService team;

    public CommunicationCoach(AiGateway gateway, AiServiceClient client, TeamService team) {
        this.gateway = gateway;
        this.client = client;
        this.team = team;
    }

    public AiController.RefineResponse refine(UUID ownerId, String text, String instruction, String language) {
        AiContracts.ProviderInfo info = gateway.ensureAllowed(ownerId, false);
        Pseudonymizer pseudonymizer = new Pseudonymizer(team.all(ownerId));
        String safe = pseudonymizer.pseudonymize(text);
        AiContracts.RefineResponse response = gateway.execute(ownerId, "REFINE",
                Hashing.sha256Hex(instruction + ":" + safe),
                () -> client.refine(new AiContracts.RefineRequest(safe, instruction, language)),
                AiContracts.RefineResponse::usage);
        return new AiController.RefineResponse(text, pseudonymizer.reidentify(response.text()),
                response.usage() != null && response.usage().simulated(), info.provider());
    }
}

package se.fk.rimfrost.framework.regel.manuell.logic;

import java.util.UUID;
import jakarta.inject.Inject;
import jakarta.ws.rs.core.Response;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import se.fk.rimfrost.framework.handlaggning.adapter.HandlaggningAdapter;
import se.fk.rimfrost.framework.handlaggning.exception.HandlaggningException;
import se.fk.rimfrost.framework.handlaggning.model.Handlaggning;
import se.fk.rimfrost.framework.handlaggning.model.HandlaggningUpdate;
import se.fk.rimfrost.framework.regel.integration.config.RegelConfigProvider;
import se.fk.rimfrost.framework.regel.manuell.logic.dto.Anvandare;
import se.fk.rimfrost.framework.regel.manuell.logic.dto.Informationsaccess;
import se.fk.rimfrost.framework.regel.manuell.logic.dto.RegelManuellReadResponse;
import se.fk.rimfrost.framework.regel.manuell.logic.identity.UserIdentityHolder;
import se.fk.rimfrost.framework.regel.oul.logic.OulUppgiftService;
import se.fk.rimfrost.framework.regel.oul.logic.entity.OulCorrelationData;

//Middleware that handles the read and update operations to handlaggningService.
//T is the GET operations response body and Y is the PATCH operations body.
@SuppressWarnings("unused")
public abstract class RegelManuellMiddlewareService<T, Y> implements RegelManuellMiddlewareServiceInterface<T, Y>
{
   private static final Logger LOGGER = LoggerFactory.getLogger(RegelManuellMiddlewareService.class);

   @Inject
   RegelManuellServiceInterface<T, Y> regelService;

   @Inject
   HandlaggningAdapter handlaggningAdapter;

   @Inject
   RegelAccessGuard regelAccessGuard;

   @Inject
   RegelConfigProvider regelConfigProvider;

   @Inject
   OulUppgiftService oulUppgiftService;

   @Inject
   UserIdentityHolder userIdentityHolder;

   @Override
   public RegelManuellReadResponse<T> read(UUID handlaggningId)
   {
      var correlation = getCorrelation(handlaggningId);
      var handlaggning = getHandlaggning(correlation.handlaggningInstanceBaseUrl(), handlaggningId);
      regelAccessGuard.verifyAccess(handlaggning);
      var informationsaccess = buildInformationsaccess(handlaggning, correlation.oulUppgiftId());
      var data = regelService.readData(handlaggning);
      return new RegelManuellReadResponse<>(data, informationsaccess);
   }

   @Override
   public void update(UUID handlaggningId, Y request)
   {
      var correlation = getCorrelation(handlaggningId);
      var handlaggning = getHandlaggning(correlation.handlaggningInstanceBaseUrl(), handlaggningId);
      regelAccessGuard.verifyAccess(handlaggning);
      var handlaggningUpdate = regelService.updateData(handlaggning, request);
      updateHandlaggning(correlation.handlaggningInstanceBaseUrl(), handlaggningUpdate);
   }

   @Override
   public void done(UUID handlaggningId)
   {
      regelAccessGuard.verifyAccess(handlaggningId);
      regelService.done(handlaggningId);
   }

   /**
    * Retrieves stored correlation data for the given handläggning. Throws HTTP 500
    * if none is found, since the base URL and uppgift ID are required for all subsequent calls.
    */
   private OulCorrelationData getCorrelation(UUID handlaggningId)
   {
      var correlation = oulUppgiftService.getCorrelationData(handlaggningId);
      if (correlation == null)
      {
         LOGGER.error("Correlation data not found for handlaggningId: {}", handlaggningId);
         throw new RegelManuellException(Response.Status.INTERNAL_SERVER_ERROR, "Correlation data not found");
      }
      return correlation;
   }

   /**
    * Reads the handläggning using the per-request base URL from stored correlation data (FRALL-FR-07).
    */
   private Handlaggning getHandlaggning(String baseUrl, UUID handlaggningId)
   {
      try
      {
         return handlaggningAdapter.readHandlaggning(baseUrl, handlaggningId);
      }
      catch (HandlaggningException e)
      {
         LOGGER.error("Error reading handlaggning for handlaggningsId: " + handlaggningId, e);
         throw new RegelManuellException(toHttpStatus(e), e.getMessage(), e);
      }
   }

   /**
    * Delegates the handläggning update to {@link HandlaggningAdapter} using the per-request
    * base URL from stored correlation data (FRALL-FR-07). Maps {@link HandlaggningException}
    * to an appropriate HTTP status.
    */
   private void updateHandlaggning(String baseUrl, HandlaggningUpdate handlaggningUpdate)
   {
      try
      {
         handlaggningAdapter.updateHandlaggning(baseUrl, handlaggningUpdate);
      }
      catch (HandlaggningException e)
      {
         if (e.getErrorType() == HandlaggningException.ErrorType.CONFLICT)
         {
            LOGGER.error(
                  "Version conflict while attempting to update handlaggning with id: {}. Programming fault in regel service?",
                  handlaggningUpdate.handlaggning().id(), e);
            throw new RegelManuellException(Response.Status.INTERNAL_SERVER_ERROR,
                  "Version conflict while attempting to update handlaggning with id: " + handlaggningUpdate.handlaggning().id()
                        + ". Programming fault in regel service?",
                  e);
         }

         LOGGER.error("Error in update for handlaggningsId: {}", handlaggningUpdate.handlaggning().id(), e);
         throw new RegelManuellException(toHttpStatus(e), e.getMessage(), e);
      }
   }

   /**
    * Builds the informationsaccess data returned alongside the rule-specific response (FRMM-FR-09).
    * Receives only the {@code oulUppgiftId} needed from correlation to avoid passing the full object.
    */
   private Informationsaccess buildInformationsaccess(Handlaggning handlaggning, UUID oulUppgiftId)
   {
      var identity = userIdentityHolder.getIdentity();
      var regel = regelConfigProvider.getConfig().getRegel();
      return new Informationsaccess(
            oulUppgiftId,
            regel.getId(),
            String.valueOf(regel.getVersion()),
            new Anvandare(identity.typId(), identity.varde()));
   }

   private static Response.Status toHttpStatus(HandlaggningException e) {
      return switch (e.getErrorType()) {
         case NOT_FOUND -> Response.Status.NOT_FOUND;
         case BAD_REQUEST -> Response.Status.BAD_REQUEST;
         case SERVICE_UNAVAILABLE -> Response.Status.SERVICE_UNAVAILABLE;
         default -> Response.Status.INTERNAL_SERVER_ERROR;
      };
   }
}

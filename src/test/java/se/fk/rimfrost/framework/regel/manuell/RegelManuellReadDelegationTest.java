package se.fk.rimfrost.framework.regel.manuell;

import io.quarkus.test.InjectMock;
import io.quarkus.test.common.QuarkusTestResource;
import io.quarkus.test.junit.QuarkusTest;
import jakarta.inject.Inject;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import se.fk.rimfrost.framework.handlaggning.adapter.HandlaggningAdapter;
import se.fk.rimfrost.framework.handlaggning.model.Handlaggning;
import se.fk.rimfrost.framework.handlaggning.model.Yrkande;
import se.fk.rimfrost.framework.regel.manuell.helpers.WireMockRegelManuell;
import se.fk.rimfrost.framework.regel.manuell.logic.RegelAccessGuard;
import se.fk.rimfrost.framework.regel.manuell.logic.RegelManuellMiddlewareServiceTest;
import se.fk.rimfrost.framework.regel.manuell.logic.RegelManuellTestService;
import se.fk.rimfrost.framework.regel.manuell.logic.entity.ImmutableIdtyp;
import se.fk.rimfrost.framework.regel.manuell.logic.identity.UserIdentityHolder;
import se.fk.rimfrost.framework.regel.oul.logic.OulUppgiftService;
import se.fk.rimfrost.framework.regel.RegelTestData;
import se.fk.rimfrost.framework.regel.oul.logic.entity.OulCorrelationData;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Verifies FRMM-FR-04.2: GET /{handlaggningId} delegates to readData() and returns its result.
 */
@QuarkusTest
@QuarkusTestResource.List(
{
      @QuarkusTestResource(WireMockRegelManuell.class)
})
public class RegelManuellReadDelegationTest
{
   @Inject
   RegelManuellMiddlewareServiceTest service;

   @InjectMock
   HandlaggningAdapter handlaggningAdapter;

   @InjectMock
   RegelManuellTestService regelService;

   @InjectMock
   RegelAccessGuard regelAccessGuard;

   @InjectMock
   OulUppgiftService oulUppgiftService;

   @Inject
   UserIdentityHolder userIdentityHolder;

   @Test
   @DisplayName("FRMM-FR-04.2: read() delegerar till readData() och returnerar regelimplementationens svar")
   void read_should_delegate_to_readData_and_return_its_result() throws Exception
   {
      var handlaggning = buildHandlaggning();
      when(handlaggningAdapter.readHandlaggning(any(), any())).thenReturn(handlaggning);
      when(regelService.readData(handlaggning)).thenReturn("expectedResult");
      givenCorrelationData();
      userIdentityHolder.setIdentity(ImmutableIdtyp.builder().typId("PERSONNR").varde("19901010-1234").build());

      var result = service.read(handlaggning.id());

      assertEquals("expectedResult", result.data());
      verify(regelAccessGuard).verifyAccess(handlaggning);
      verify(regelService).readData(handlaggning);
   }

   private Handlaggning buildHandlaggning()
   {
      var yrkande = mock(Yrkande.class);
      when(yrkande.rollerIYrkande()).thenReturn(Collections.emptyList());
      var handlaggning = mock(Handlaggning.class);
      when(handlaggning.id()).thenReturn(UUID.randomUUID());
      when(handlaggning.version()).thenReturn(1);
      when(handlaggning.skapadTS()).thenReturn(OffsetDateTime.now());
      when(handlaggning.handlaggningspecifikationId()).thenReturn(UUID.randomUUID());
      when(handlaggning.yrkande()).thenReturn(yrkande);
      return handlaggning;
   }

   private void givenCorrelationData()
   {
      var correlationData = mock(OulCorrelationData.class);
      when(correlationData.oulUppgiftId()).thenReturn(UUID.randomUUID());
      when(correlationData.handlaggningInstanceBaseUrl()).thenReturn(RegelTestData.HANDLAGGNING_INSTANCE_BASE_URL);
      when(oulUppgiftService.getCorrelationData(any())).thenReturn(correlationData);
   }
}

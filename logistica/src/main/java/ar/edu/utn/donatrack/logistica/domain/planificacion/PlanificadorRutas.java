package ar.edu.utn.donatrack.logistica.domain.planificacion;

import java.util.UUID;

public interface PlanificadorRutas {
  UUID enviarLote(LoteDonaciones lote);
}

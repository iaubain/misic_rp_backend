package rw.misic.parkingmanager.operations.service.common;

import org.springframework.stereotype.Service;
import rw.misic.parkingmanager.operations.models.common.PlatePatternDto;
import rw.misic.parkingmanager.operations.models.database.parking_manager.PlatePattern;
import rw.misic.parkingmanager.operations.repository.read.parking_manager.PlatePatternReadRepository;
import rw.misic.parkingmanager.operations.repository.write.parking_manager.PlatePatternWriteRepository;
import rw.misic.parkingmanager.utilities.service.AbstractCrudService;

@Service
public class PlatePatternServiceImpl
        extends AbstractCrudService<PlatePattern, String, PlatePatternDto>
        implements PlatePatternService {

    public PlatePatternServiceImpl(
            PlatePatternWriteRepository writeRepo,
            PlatePatternReadRepository readRepo
    ) {
        super(writeRepo, readRepo, readRepo);
    }

    @Override
    protected PlatePattern toEntity(PlatePatternDto req) {
        PlatePattern pp = new PlatePattern();
        pp.setCountry(req.country());
        pp.setCountryCode(req.countryCode());
        pp.setFlagLocal(req.flagLocal());
        pp.setFlagUrl(req.flagUrl());
        pp.setPatterns(req.patterns());
        pp.setSortOrder(req.sortOrder());
        return pp;
    }

    @Override
    protected void applyUpdate(PlatePattern existing, PlatePatternDto req) {
        if (req.country() != null) existing.setCountry(req.country());
        if (req.countryCode() != null) existing.setCountryCode(req.countryCode());
        if (req.flagLocal() != null) existing.setFlagLocal(req.flagLocal());
        if (req.flagUrl() != null) existing.setFlagUrl(req.flagUrl());
        if (req.patterns() != null) existing.setPatterns(req.patterns());
        if (req.sortOrder() != null) existing.setSortOrder(req.sortOrder());
    }

    @Override
    protected String entityName() {
        return "PlatePattern";
    }
}

package rw.misic.parkingmanager.utilities.query;

import org.springframework.data.domain.Page;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.repository.NoRepositoryBean;

@NoRepositoryBean
public interface FilterableRepository<E> extends JpaSpecificationExecutor<E> {

    default Page<E> findAllWithFilter(FilterRequest request) {
        return findAll(SpecificationBuilder.build(request), SpecificationBuilder.toPageable(request));
    }

    default PageResponse<E> filter(FilterRequest request) {
        return PageResponse.from(findAllWithFilter(request));
    }
}

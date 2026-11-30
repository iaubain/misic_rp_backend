package rw.misic.parkingmanager.utilities.repository;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.repository.NoRepositoryBean;

import java.util.List;

@NoRepositoryBean
public interface ReadOnlyRepository<T, ID> extends JpaRepository<T, ID> {

    @Override
    default <S extends T> S save(S entity) {
        throw new UnsupportedOperationException("save is not supported on a read-only repository");
    }

    @Override
    default <S extends T> List<S> saveAll(Iterable<S> entities) {
        throw new UnsupportedOperationException("saveAll is not supported on a read-only repository");
    }

    @Override
    default void delete(T entity) {
        throw new UnsupportedOperationException("delete is not supported on a read-only repository");
    }

    @Override
    default void deleteById(ID id) {
        throw new UnsupportedOperationException("deleteById is not supported on a read-only repository");
    }

    @Override
    default void deleteAll(Iterable<? extends T> entities) {
        throw new UnsupportedOperationException("deleteAll is not supported on a read-only repository");
    }

    @Override
    default void deleteAllById(Iterable<? extends ID> ids) {
        throw new UnsupportedOperationException("deleteAllById is not supported on a read-only repository");
    }

    @Override
    default void deleteAll() {
        throw new UnsupportedOperationException("deleteAll is not supported on a read-only repository");
    }
}

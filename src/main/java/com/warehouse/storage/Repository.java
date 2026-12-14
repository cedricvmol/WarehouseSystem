package com.warehouse.storage;

import java.sql.SQLException;
import java.util.List;
import java.util.Optional;


public interface Repository<T,ID>{

    ID insert(T item) throws SQLException;
    Optional<T> findById(ID id) throws SQLException;
    List<T> findAll() throws SQLException;
    void update(T item) throws SQLException;
    void delete(ID id) throws SQLException;

}

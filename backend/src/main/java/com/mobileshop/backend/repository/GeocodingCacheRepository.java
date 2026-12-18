package com.mobileshop.backend.repository;

import com.mobileshop.backend.entity.GeocodingCache;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;

import java.util.Optional;

@Repository
public interface GeocodingCacheRepository extends JpaRepository<GeocodingCache, Long> {

    Optional<GeocodingCache> findByQueryHash(String queryHash);
}

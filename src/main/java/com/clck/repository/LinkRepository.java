package com.clck.repository;

import com.clck.domain.ShortLink;
import java.util.List;
import java.util.Optional;

/**
 * Хранит неизменяемые записи по кодам с учётом регистра.
 * Все операции используют монитор экземпляра репозитория.
 * Сервис удерживает его на время составных операций.
 */
public interface LinkRepository {
    /**
     * Сохраняет ссылку, только если её код свободен.
     * @param link новая ссылка
     */
    void save(ShortLink link);

    /**
     * Ищет ссылку по коду среди всех сессий.
     * @param code короткий код
     * @return найденная ссылка или пустой результат
     */
    Optional<ShortLink> findByCode(String code);

    /**
     * Учитывает переход и удаляет ссылку при достижении лимита.
     * @param code короткий код
     * @return true, если после перехода ссылка удалена
     */
    boolean incrementClicks(String code);

    /**
     * Заменяет существующую запись того же владельца.
     * @param link обновлённая ссылка
     */
    void update(ShortLink link);

    /**
     * Удаляет запись, если она совпадает с переданной.
     * @param link проверенная ссылка
     */
    void delete(ShortLink link);

    /** Удаляет просроченные ссылки и ссылки с исчерпанным лимитом. */
    void deleteExpired();

    /**
     * Проверяет доступность кода.
     * @param code короткий код
     * @return true, если код занят
     */
    boolean exists(String code);

    /**
     * Возвращает состояние хранилища на момент вызова.
     * @return все сохранённые ссылки
     */
    List<ShortLink> findAll();
}

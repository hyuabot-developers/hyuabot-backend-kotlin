-- KEYS[1]: 제보 대상·종류별 설치 ID 집합
-- KEYS[2]: 날짜별 제보 수 hash (field = 대상 해시:종류)
-- KEYS[3]: 날짜별 설치 ID가 남긴 제보 집합
-- KEYS[4]: 설치 ID별 최소 간격 키
-- ARGV[1]: 설치 ID, ARGV[2]: hash field, ARGV[3]: 만료 epoch 초, ARGV[4]: 최소 간격 초, ARGV[5]: 하루 제보 상한
if redis.call('SISMEMBER', KEYS[1], ARGV[1]) == 1 then
    return tonumber(redis.call('HGET', KEYS[2], ARGV[2]) or 0)
end
if redis.call('SCARD', KEYS[3]) >= tonumber(ARGV[5]) then
    return -2
end
if not redis.call('SET', KEYS[4], '1', 'NX', 'EX', ARGV[4]) then
    return -1
end
redis.call('SADD', KEYS[1], ARGV[1])
redis.call('SADD', KEYS[3], ARGV[2])
local count = redis.call('HINCRBY', KEYS[2], ARGV[2], 1)
redis.call('EXPIREAT', KEYS[1], ARGV[3])
redis.call('EXPIREAT', KEYS[2], ARGV[3])
redis.call('EXPIREAT', KEYS[3], ARGV[3])
return count

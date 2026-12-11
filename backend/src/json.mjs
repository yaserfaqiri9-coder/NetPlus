import makeJson from 'json-bigint';
export const exactJson = makeJson({ useNativeBigInt:true, protoAction:'error', constructorAction:'error' });
export function json(c,value,status=200) {
  return c.body(exactJson.stringify(value),status,{'Content-Type':'application/json; charset=UTF-8'});
}
